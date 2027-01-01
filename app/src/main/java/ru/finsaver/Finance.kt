package ru.finsaver

import androidx.compose.runtime.*
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.gson.Gson
import java.io.IOException
import java.math.BigDecimal
import java.time.YearMonth
import kotlinx.coroutines.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody

data class Account(
    val id: String,
    val name: String,
    val currency: String,
    val balance: BigDecimal,
    val type: String,
)

data class Category(val id: String, val name: String, val type: String)

data class Entry(
    val id: String,
    val accountId: String,
    val accountName: String?,
    val accountCurrency: String?,
    val amount: BigDecimal,
    val amountInRub: BigDecimal?,
    val categoryName: String?,
    val transactionDate: String,
    val type: String,
    val comment: String?,
)

data class Session(val accessToken: String)

data class Ledger(
    val month: YearMonth,
    val accounts: List<Account>,
    val categories: List<Category>,
    val entries: List<Entry>,
)

const val TRANSFER = "Перевод между счетами"

fun decimal(s: String) =
    s.trim()
        .replace(',', '.')
        .takeIf { it.matches(Regex("[0-9]{1,14}([.][0-9]{1,2})?")) }
        ?.toBigDecimalOrNull()

fun Ledger.totals() =
    accounts.groupBy { it.currency }.mapValues { (_, items) -> items.sumOf { it.balance } }

fun Ledger.stats(type: String) =
    entries
        .filter { it.type == type && it.categoryName != TRANSFER }
        .groupBy { it.categoryName ?: "Другое" }
        .mapValues { (_, rows) ->
            rows.sumOf {
                it.amountInRub ?: if (it.accountCurrency == "RUB") it.amount else BigDecimal.ZERO
            }
        }
        .toList()
        .sortedByDescending { it.second }

class HttpError(val status: Int) : IOException()

class Api(private val base: String = BuildConfig.API) {
    private val http =
        OkHttpClient.Builder().followRedirects(false).retryOnConnectionFailure(false).build()
    private val gson = Gson()
    var token = ""

    fun request(path: String, body: Any? = null, delete: Boolean = false): String {
        val req = Request.Builder().url(base.trimEnd('/') + path)
        if (token.isNotBlank()) req.header("Authorization", "Bearer $token")
        if (delete) req.delete()
        else if (body != null)
            req.post(gson.toJson(body).toRequestBody("application/json".toMediaType()))
        http.newCall(req.build()).execute().use {
            if (!it.isSuccessful) throw HttpError(it.code)
            return it.body?.string().orEmpty()
        }
    }

    fun login(email: String, password: String, register: Boolean) {
        val path = if (register) "/auth/register" else "/auth/login"
        token =
            gson
                .fromJson(
                    request(path, mapOf("email" to email, "password" to password)),
                    Session::class.java,
                )
                .accessToken
                .also { require(it.isNotBlank()) }
    }

    suspend fun load(m: YearMonth) = coroutineScope {
        val accounts = async {
            gson.fromJson(request("/accounts"), Array<Account>::class.java).toList()
        }
        val cats =
            listOf("INCOME", "EXPENSE").map { type ->
                async {
                    gson
                        .fromJson(request("/categories?type=$type"), Array<Category>::class.java)
                        .toList()
                }
            }
        val rows =
            gson.fromJson(
                request("/transactions?from=${m.atDay(1)}&to=${m.atEndOfMonth()}"),
                Array<Entry>::class.java,
            )
        Ledger(
            m,
            accounts.await(),
            cats.awaitAll().flatten(),
            rows.sortedByDescending { it.transactionDate },
        )
    }
}

class Finance : ViewModel() {
    private val api = Api()
    var email by mutableStateOf("")
    var ledger by mutableStateOf<Ledger?>(null)
    var busy by mutableStateOf(false)
    var problem by mutableStateOf("")
    var form by mutableStateOf("")
    var tab by mutableIntStateOf(0)
    var month by mutableStateOf(YearMonth.now())

    fun logout() {
        api.token = ""
        email = ""
        ledger = null
        form = ""
        problem = ""
        tab = 0
        month = YearMonth.now()
    }

    fun login(mail: String, password: String, register: Boolean) = runRequest {
        withContext(Dispatchers.IO) { api.login(mail.trim(), password, register) }
        email = mail.trim()
        refresh()
    }

    private suspend fun refresh(target: YearMonth = month) {
        ledger = withContext(Dispatchers.IO) { api.load(target) }
        month = target
    }

    fun reload(target: YearMonth = month) = runRequest { refresh(target) }

    fun save(path: String, body: Any? = null, delete: Boolean = false, target: YearMonth = month) =
        runRequest {
            try {
                withContext(Dispatchers.IO) { api.request(path, body, delete) }
            } catch (e: IOException) {
                if (e is HttpError && e.status < 500) throw e
                form = ""
                ledger = null
                problem = "Результат неизвестен. Обновите данные перед повтором."
                return@runRequest
            }
            form = ""
            ledger = null
            month = target
            try {
                refresh()
            } catch (e: Exception) {
                if (e is CancellationException || (e is HttpError && e.status in listOf(401, 403)))
                    throw e
                problem = "Сохранено. Обновите данные."
            }
        }

    private fun runRequest(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        problem = ""
        viewModelScope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (e: HttpError) {
                val signed = email.isNotEmpty()
                if (signed && e.status in listOf(401, 403)) logout()
                problem =
                    when (e.status) {
                        401,
                        403 -> if (signed) "Войдите снова" else "Проверьте почту и пароль"
                        409 -> "Такая запись уже существует"
                        400,
                        422 -> "Проверьте введённые данные и остаток на счёте"
                        else -> "Ошибка сервера (${e.status})"
                    }
            } catch (e: IOException) {
                problem = "Не удалось подключиться к серверу"
            } catch (e: Exception) {
                problem = "Не удалось прочитать ответ сервера"
            } finally {
                busy = false
            }
        }
    }
}
