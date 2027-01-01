package ru.finsaver

import java.time.YearMonth
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test

class FinanceTest {
    private val month = YearMonth.of(2024, 2)

    @Test
    fun amounts() {
        assertEquals("12.50".toBigDecimal(), decimal("12,50"))
        listOf("-1", "1.234", "3E5", "").forEach { assertNull(decimal(it)) }
    }

    @Test
    fun currencies() {
        val accounts =
            listOf("RUB", "AED", "RUB").map { Account("a", "A", it, 10.toBigDecimal(), "CASH") }
        val book = Ledger(month, accounts, emptyList(), emptyList())
        assertEquals(mapOf("RUB" to 20.toBigDecimal(), "AED" to 10.toBigDecimal()), book.totals())
    }

    @Test
    fun excludeTransfers() {
        val row =
            Entry(
                "1",
                "a",
                "A",
                "USD",
                1.toBigDecimal(),
                90.toBigDecimal(),
                "Кофе",
                "2024-02-01",
                "EXPENSE",
                null,
            )
        val book =
            Ledger(
                month,
                emptyList(),
                emptyList(),
                listOf(row, row.copy(categoryName = TRANSFER), row.copy(type = "INCOME")),
            )
        assertEquals(listOf("Кофе" to 90.toBigDecimal()), book.stats("EXPENSE"))
    }

    @Test
    fun sharedApi() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""{"accessToken":"xyz"}"""))
            repeat(4) { server.enqueue(MockResponse().setBody("[]")) }
            server.start()
            val api = Api(server.url("/api").toString())
            api.login("test@example.org", "example", false)
            runBlocking { api.load(month) }
            val login = server.takeRequest()
            assertEquals("POST", login.method)
            assertEquals("/api/auth/login", login.path)
            assertTrue(login.body.readUtf8().contains("test@example.org"))
            val paths =
                List(4) {
                    val req = server.takeRequest()
                    assertEquals("Bearer xyz", req.getHeader("Authorization"))
                    req.path
                }
            assertTrue("/api/transactions?from=2024-02-01&to=2024-02-29" in paths)
        }
    }
}
