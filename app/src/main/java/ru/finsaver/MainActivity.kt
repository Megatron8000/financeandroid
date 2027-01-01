package ru.finsaver

import android.os.Bundle
import androidx.activity.*
import androidx.activity.compose.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.*
import java.math.BigDecimal
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale

val pine = Color(0xff103d36)
val green = Color(0xff00785e)
val muted = Color(0xff57706a)
val mint = Color(0xffb6f5cf)
val financeTheme =
    lightColorScheme(
        primary = green,
        background = Color(0xfff4f7f5),
        onBackground = pine,
        surface = Color.White,
        onSurface = pine,
        secondaryContainer = mint,
        onSecondaryContainer = pine,
    )
val ru = Locale.forLanguageTag("ru-RU")

fun BigDecimal.money() = String.format(ru, "%,.2f", this)

val kinds = linkedMapOf("EXPENSE" to "Расход", "INCOME" to "Доход", "TRANSFER" to "Перевод")
val types =
    linkedMapOf("NON_CASH" to "Безналичный", "CASH" to "Наличные", "SAVINGS" to "Сбережения")

class MainActivity : ComponentActivity() {
    private val vm: Finance by viewModels()

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        enableEdgeToEdge()
        setContent { MaterialTheme(colorScheme = financeTheme) { App(vm) } }
    }
}

@Composable
fun App(v: Finance) {
    val tabs = listOf("Обзор", "История", "Счета", "Анализ")
    val icons =
        listOf(Icons.Default.Home, Icons.Default.List, Icons.Default.AccountBox, Icons.Default.Info)
    val main = v.email.isNotBlank() && v.form.isEmpty()
    BackHandler(v.form.isNotEmpty() || v.tab != 0) {
        if (!v.busy) {
            if (v.form.isNotEmpty()) v.form = "" else v.tab = 0
            v.problem = ""
        }
    }
    Scaffold(
        bottomBar = {
            if (main)
                NavigationBar(containerColor = Color.White) {
                    tabs.forEachIndexed { i, name ->
                        NavigationBarItem(
                            v.tab == i,
                            { v.tab = i },
                            { Icon(icons[i], null) },
                            enabled = !v.busy,
                            label = { Text(name) },
                        )
                    }
                }
        }
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).imePadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (v.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (v.problem.isNotBlank())
                Text(v.problem, Modifier.padding(12.dp), color = MaterialTheme.colorScheme.error)
            val book = v.ledger
            when {
                v.email.isEmpty() -> Login(v)
                book == null ->
                    if (!v.busy) {
                        Button({ v.reload() }) { Text("Обновить") }
                        TextButton({ v.logout() }) { Text("Выйти") }
                    }
                !main -> key(v.form) { Editor(v, book) }
                else ->
                    key(v.tab, book.month) {
                        LazyColumn(
                            Modifier.widthIn(max = 640.dp).fillMaxSize(),
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            item {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        tabs[v.tab],
                                        Modifier.weight(1f),
                                        fontSize = 26.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    IconButton({ v.reload() }, enabled = !v.busy) {
                                        Icon(Icons.Default.Refresh, "Обновить")
                                    }
                                    TextButton({ v.form = "profile" }, enabled = !v.busy) {
                                        Text("Профиль")
                                    }
                                }
                            }
                            if (v.tab == 0) {
                                item {
                                    Surface(
                                        shape = RoundedCornerShape(24.dp),
                                        color = pine,
                                        contentColor = Color.White,
                                    ) {
                                        Column(Modifier.fillMaxWidth().padding(22.dp)) {
                                            Text("На всех счетах · сейчас", color = mint)
                                            Spacer(Modifier.height(8.dp))
                                            if (book.accounts.isEmpty())
                                                Text("Добавьте первый счёт", fontSize = 22.sp)
                                            book.totals().forEach { (currency, total) ->
                                                Text(
                                                    "${total.money()} $currency",
                                                    fontSize = 28.sp,
                                                    fontWeight = FontWeight.Bold,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            if (v.tab in 0..1)
                                item {
                                    if (book.accounts.isEmpty())
                                        Action("Создать счёт", v) { v.form = "account" }
                                    else
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            kinds.forEach { (k, s) ->
                                                Button(
                                                    { v.form = k },
                                                    Modifier.weight(1f).heightIn(min = 48.dp),
                                                    enabled = !v.busy,
                                                    contentPadding = PaddingValues(4.dp),
                                                ) {
                                                    Text(s)
                                                }
                                            }
                                        }
                                }
                            if (v.tab != 2)
                                item {
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        Arrangement.SpaceBetween,
                                        Alignment.CenterVertically,
                                    ) {
                                        IconButton(
                                            { v.reload(book.month.minusMonths(1)) },
                                            enabled = !v.busy,
                                        ) {
                                            Icon(Icons.Default.KeyboardArrowLeft, "Назад")
                                        }
                                        Text(
                                            book.month
                                                .format(
                                                    DateTimeFormatter.ofPattern("LLLL yyyy", ru)
                                                )
                                                .replaceFirstChar { it.uppercase() },
                                            fontWeight = FontWeight.Bold,
                                        )
                                        IconButton(
                                            { v.reload(book.month.plusMonths(1)) },
                                            enabled = !v.busy,
                                        ) {
                                            Icon(Icons.Default.KeyboardArrowRight, "Вперёд")
                                        }
                                    }
                                }
                            when (v.tab) {
                                2 -> {
                                    items(book.accounts) { a ->
                                        Line(
                                            a.name,
                                            types[a.type].orEmpty(),
                                            "${a.balance.money()} ${a.currency}",
                                        )
                                    }
                                    item { Action("Добавить счёт", v) { v.form = "account" } }
                                    item {
                                        OutlinedButton(
                                            { v.form = "category" },
                                            Modifier.fillMaxWidth(),
                                            enabled = !v.busy,
                                        ) {
                                            Text("Новая категория")
                                        }
                                    }
                                }
                                3 -> {
                                    item {
                                        Text(
                                            "По категориям в рублях · без переводов",
                                            color = muted,
                                        )
                                    }
                                    for (kind in listOf("EXPENSE", "INCOME")) {
                                        val rows = book.stats(kind)
                                        val total = rows.sumOf { it.second }
                                        item {
                                            Text(
                                                (if (kind == "EXPENSE") "Расходы" else "Доходы") +
                                                    " · " +
                                                    total.money() +
                                                    " ₽",
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 20.sp,
                                            )
                                        }
                                        items(rows) { (name, sum) ->
                                            Line(name, "", sum.money() + " ₽")
                                            if (total.signum() > 0)
                                                LinearProgressIndicator(
                                                    progress = { sum.toFloat() / total.toFloat() },
                                                    modifier = Modifier.fillMaxWidth(),
                                                )
                                        }
                                    }
                                }
                                else -> {
                                    if (book.entries.isEmpty())
                                        item { Text("За этот месяц операций нет", color = muted) }
                                    items(if (v.tab == 0) book.entries.take(5) else book.entries) {
                                        e ->
                                        val income = e.type == "INCOME"
                                        val account = book.accounts.find { it.id == e.accountId }
                                        val label =
                                            listOfNotNull(
                                                    e.accountName ?: account?.name,
                                                    e.comment?.takeIf { it.isNotBlank() },
                                                    LocalDate.parse(e.transactionDate)
                                                        .format(
                                                            DateTimeFormatter.ofPattern("d MMM", ru)
                                                        ),
                                                )
                                                .joinToString(" · ")
                                        Line(
                                            e.categoryName ?: "Операция",
                                            label,
                                            (if (income) "+" else "−") +
                                                e.amount.money() +
                                                " " +
                                                (e.accountCurrency ?: account?.currency.orEmpty()),
                                            if (income) green else pine,
                                            Modifier.clickable(enabled = !v.busy) {
                                                v.form = "entry/" + e.id
                                            },
                                        )
                                    }
                                    if (v.tab == 0 && book.entries.size > 5)
                                        item {
                                            TextButton({ v.tab = 1 }) { Text("Все операции →") }
                                        }
                                }
                            }
                        }
                    }
            }
        }
    }
}

@Composable
fun Line(
    name: String,
    detail: String,
    value: String,
    color: Color = pine,
    modifier: Modifier = Modifier,
) {
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 8.dp)) {
                Text(name, fontWeight = FontWeight.SemiBold)
                if (detail.isNotEmpty()) Text(detail, color = muted, fontSize = 13.sp)
            }
            Text(value, Modifier.widthIn(max = 155.dp), color = color, fontWeight = FontWeight.Bold)
        }
    }
}
