package ru.finsaver

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.*
import java.time.*

@Composable
fun Action(label: String, v: Finance, valid: Boolean = true, click: () -> Unit) {
    Button(click, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = valid && !v.busy) {
        Text(label)
    }
}

@Composable
fun Field(
    label: String,
    value: String,
    keyboard: KeyboardType = KeyboardType.Text,
    change: (String) -> Unit,
) {
    OutlinedTextField(
        value,
        change,
        Modifier.fillMaxWidth(),
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        visualTransformation =
            if (keyboard == KeyboardType.Password) PasswordVisualTransformation()
            else VisualTransformation.None,
    )
}

@Composable
fun Pick(label: String, values: Map<String, String>, selected: String, choose: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton({ open = true }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            Text("$label · " + (values[selected] ?: "Выберите"), Modifier.weight(1f))
            Text("▾")
        }
        DropdownMenu(open, { open = false }) {
            values.forEach { (k, s) ->
                DropdownMenuItem(
                    { Text(s) },
                    {
                        choose(k)
                        open = false
                    },
                )
            }
        }
    }
}

@Composable
fun Sheet(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.widthIn(max = 540.dp)
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        content = content,
    )
}

@Composable
fun Login(v: Finance) = Sheet {
    var register by remember { mutableStateOf(false) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    Spacer(Modifier.height(46.dp))
    Text("Финтрекер", fontSize = 34.sp, fontWeight = FontWeight.Bold)
    Text(
        if (register) "Новый аккаунт для сайта и приложения"
        else "Войдите с почтой и паролем от сайта",
        color = muted,
    )
    Field("Почта", email, KeyboardType.Email) { email = it }
    Field(if (register) "Пароль · от 8 символов" else "Пароль", password, KeyboardType.Password) {
        password = it
    }
    Action(
        if (register) "Создать аккаунт" else "Войти",
        v,
        '@' in email && password.length in (if (register) 8 else 6)..100,
    ) {
        v.login(email, password, register)
    }
    TextButton(
        {
            register = !register
            v.problem = ""
            password = ""
        },
        enabled = !v.busy,
    ) {
        Text(if (register) "Уже есть аккаунт" else "Зарегистрироваться")
    }
}

@Composable
fun Editor(v: Finance, b: Ledger) = Sheet {
    val mode = v.form
    var name by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf("EXPENSE") }
    TextButton(
        {
            v.form = ""
            v.problem = ""
        },
        enabled = !v.busy,
    ) {
        Text("← Назад")
    }
    Text(
        when (mode) {
            "profile" -> "Профиль"
            "account" -> "Новый счёт"
            "category" -> "Новая категория"
            else -> kinds[mode] ?: "Операция"
        },
        fontSize = 26.sp,
        fontWeight = FontWeight.Bold,
    )
    when {
        mode == "profile" -> {
            Text(v.email)
            Text(BuildConfig.API, color = muted)
            Action("Выйти", v) { v.logout() }
        }
        mode == "account" -> {
            var type by remember { mutableStateOf("NON_CASH") }
            var currency by remember { mutableStateOf("RUB") }
            var rate by remember { mutableStateOf("0") }
            Field("Название", name) { name = it.take(100) }
            Pick("Тип", types, type) { type = it }
            Pick(
                "Валюта",
                listOf("RUB", "BYN", "USD", "CNY", "AED").associateWith { it },
                currency,
            ) {
                currency = it
            }
            val savings = type == "SAVINGS"
            if (savings) Field("Годовая ставка, %", rate, KeyboardType.Decimal) { rate = it }
            val percent = decimal(rate)
            Action(
                "Создать",
                v,
                name.isNotBlank() && (!savings || percent != null && percent <= 100.toBigDecimal()),
            ) {
                v.save(
                    "/accounts",
                    mapOf(
                        "name" to name.trim(),
                        "currency" to currency,
                        "type" to type,
                        "interestRate" to if (savings) percent else null,
                    ),
                )
            }
        }
        mode == "category" -> {
            Field("Название", name) { name = it.take(50) }
            Pick("Тип", kinds.filterKeys { it != "TRANSFER" }, kind) { kind = it }
            Action("Создать", v, name.isNotBlank() && name.trim() != TRANSFER) {
                v.save("/categories", mapOf("name" to name.trim(), "type" to kind))
            }
        }
        mode.startsWith("entry/") -> {
            val e = b.entries.first { it.id == mode.substringAfter("/") }
            Text(
                e.categoryName.orEmpty() +
                    " · " +
                    e.amount.money() +
                    " " +
                    e.accountCurrency.orEmpty()
            )
            Text(e.accountName.orEmpty() + " · " + e.transactionDate)
            Text(e.comment.orEmpty())
            var confirm by remember { mutableStateOf(false) }
            if (e.categoryName != TRANSFER && e.type != "TRANSFER") {
                if (confirm) Text("Удалить операцию и изменить остаток на счёте?")
                Action(if (confirm) "Да, удалить" else "Удалить операцию", v) {
                    if (confirm) v.save("/transactions/" + e.id, delete = true) else confirm = true
                }
            }
        }
        else -> {
            var source by remember { mutableStateOf(b.accounts.first().id) }
            val account = b.accounts.first { it.id == source }
            val transfer = mode == "TRANSFER"
            val accounts = b.accounts.associate { it.id to "${it.name} · ${it.currency}" }
            val choices =
                if (transfer) accounts.filterKeys { it != source }
                else
                    b.categories
                        .filter { it.type == mode && it.name != TRANSFER }
                        .associate { it.id to it.name }
            var other by remember(source) { mutableStateOf("") }
            var raw by remember { mutableStateOf("") }
            var date by remember { mutableStateOf(LocalDate.now().toString()) }
            Field("Сумма · ${account.currency}", raw, KeyboardType.Decimal) { raw = it }
            Pick(if (transfer) "Откуда" else "Счёт", accounts, source) { source = it }
            Text("Остаток · ${account.balance.money()} ${account.currency}", color = muted)
            if (choices.isEmpty())
                Text(
                    if (transfer) "Добавьте второй счёт в разделе «Счета»"
                    else "Создайте категорию в разделе «Счета»"
                )
            else Pick(if (transfer) "Куда" else "Категория", choices, other) { other = it }
            Field("Дата · ГГГГ-ММ-ДД", date) { date = it }
            Field("Комментарий", name) { name = it.take(500) }
            val day = runCatching { LocalDate.parse(date) }.getOrNull()
            val sum = decimal(raw)
            val insufficient = sum != null && mode != "INCOME" && sum > account.balance
            if (insufficient) Text("Недостаточно средств", color = financeTheme.error)
            if (day == null) Text("Проверьте дату", color = financeTheme.error)
            Action(
                "Сохранить",
                v,
                day != null && sum != null && sum.signum() > 0 && !insufficient && other in choices,
            ) {
                val fields =
                    mutableMapOf<String, Any?>(
                        "amount" to sum,
                        "transactionDate" to date,
                        "comment" to name.trim(),
                    )
                if (transfer) {
                    fields["fromAccountId"] = source
                    fields["toAccountId"] = other
                } else {
                    fields["accountId"] = source
                    fields["categoryId"] = other
                    fields["type"] = mode
                }
                v.save(
                    if (transfer) "/transactions/transfer" else "/transactions",
                    fields,
                    target = YearMonth.from(day!!),
                )
            }
        }
    }
}
