package com.ivy.domain.usecase.networth

import com.ivy.data.model.wealth.WealthBackup
import com.ivy.data.model.wealth.WealthFx
import com.ivy.data.repository.WealthRepository
import dagger.Lazy
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.math.BigDecimal
import java.math.MathContext
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import javax.inject.Inject

class WealthRateRefresh @Inject constructor(
    private val client: Lazy<HttpClient>,
    private val repository: WealthRepository,
) {
    data class Result(val rateDate: String, val fetchedAt: String, val missing: Set<String>)

    suspend fun refresh(reporting: String, currencies: Set<String>): Result {
        // Fetch a single public quote table. No wallet data is transmitted.
        val body = client.get().get("https://open.er-api.com/v6/latest/USD").bodyAsText()
        val observed = Instant.now()
        val (day, quotes) = parseWealthRateQuotes(body, observed)
        val base = requireNotNull(quotes[reporting]) { "The provider does not list $reporting." }
        val wanted = currencies - reporting
        val existing = repository.read().rates
        val latest = wanted.mapNotNull { code ->
            val native = quotes[code] ?: return@mapNotNull null
            val pair = existing.filter { (it.from == code && it.to == reporting) || (it.from == reporting && it.to == code) }
            val value = base.divide(native, MathContext.DECIMAL128)
            if (pair.any { it.source == "Manual" } || pair.any {
                    it.source == SOURCE && it.effectiveDate == day && it.from == code && it.rate.toBigDecimal().compareTo(value) == 0
                }) return@mapNotNull null
            WealthFx(UUID.randomUUID().toString(), code, reporting, value.toPlainString(), day, SOURCE, observed.toString())
        }
        if (latest.isNotEmpty()) repository.merge(WealthBackup(rates = latest))
        return Result(day, observed.toString(), wanted - quotes.keys)
    }

    companion object {
        const val SOURCE = "ExchangeRate-API"
    }
}

internal fun parseWealthRateQuotes(body: String, fetchedAt: Instant): Pair<String, Map<String, BigDecimal>> {
    val payload = Json.parseToJsonElement(body).jsonObject
    require(payload["result"]?.jsonPrimitive?.content == "success" && payload["base_code"]?.jsonPrimitive?.content == "USD")
    val updated = Instant.ofEpochSecond(requireNotNull(payload["time_last_update_unix"]).jsonPrimitive.content.toLong())
    require(updated.epochSecond > 0 && !updated.isAfter(fetchedAt))
    val quotes = requireNotNull(payload["rates"]).jsonObject.mapNotNull { (code, value) ->
        value.jsonPrimitive.content.toBigDecimalOrNull()?.takeIf { it.signum() > 0 }?.let { code to it }
    }.toMap()
    require(quotes["USD"]?.compareTo(BigDecimal.ONE) == 0 && quotes.size > 1)
    return updated.atZone(ZoneOffset.UTC).toLocalDate().toString() to quotes
}
