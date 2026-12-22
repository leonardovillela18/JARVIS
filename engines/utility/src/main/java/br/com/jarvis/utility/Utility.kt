package br.com.jarvis.utility

import java.math.*
import java.security.SecureRandom
import java.text.Normalizer
import java.time.*
import java.time.format.*
import java.time.temporal.ChronoUnit

fun normalize(input: String) = Normalizer.normalize(input.lowercase(), Normalizer.Form.NFD)
    .replace(Regex("\\p{M}+"), "").trim().trimEnd('?', '.', '!').replace(Regex("\\s+"), " ")
    .removePrefix("jarvis, ").removePrefix("jarvis ")

fun parseDate(value: String): LocalDate = LocalDate.parse(value,
    DateTimeFormatter.ofPattern("d/M/uuuu").withResolverStyle(ResolverStyle.STRICT))
private val numbers = "zero um dois tres quatro cinco seis sete oito nove dez onze doze treze quatorze quinze dezesseis dezessete dezoito dezenove".split(" ")
private val tens = "vinte trinta quarenta cinquenta sessenta".split(" ")
private fun count(s: String): Int? {
    val x = s.replace(" e ", " ").replace("duas", "dois").replace("uma", "um")
    x.toIntOrNull()?.let { return it.takeIf { it in 0..100000 } }
    if (x in numbers) return numbers.indexOf(x)
    val parts = x.split(" ")
    val ten = tens.indexOf(parts.first())
    if (ten < 0 || parts.size > 2) return null
    val remainder = if (parts.size == 1) 0 else numbers.indexOf(parts.last()).takeIf { it in 1..9 } ?: return null
    return (ten + 2) * 10 + remainder
}

fun minutes(input: String): Int? {
    val value = normalize(input).removePrefix("de ")
    Regex("""(\d{1,3})[:h](\d{2})""").matchEntire(value)?.let {
        val m = it.groupValues[2].toInt()
        return if (m < 60) it.groupValues[1].toInt() * 60 + m else null
    }
    val match = Regex("""(?:(.+?) horas?(?: e )?)?(?:(.+?) minutos?)?""").matchEntire(value) ?: return null
    fun part(i: Int) = if (match.groupValues[i].isBlank()) 0 else count(match.groupValues[i])
    return (part(1) ?: return null) * 60 + (part(2) ?: return null)
}

fun clockTime(input: String): LocalTime = LocalTime.parse(input.replace('h', ':'), DateTimeFormatter.ofPattern("H:mm").withResolverStyle(ResolverStyle.STRICT))
fun lunch(start: String, duration: String): LocalTime {
    val amount = requireNotNull(minutes(duration))
    require(amount in 1..720)
    return clockTime(start).plusMinutes(amount.toLong())
}

private val random = SecureRandom()
fun password(size: Int = 20): String {
    require(size in 12..128)
    val groups = listOf("abcdefghijkmnopqrstuvwxyz", "ABCDEFGHJKLMNPQRSTUVWXYZ", "23456789", "!@#%+=_-")
    val pool = groups.joinToString("")
    while (true) {
        val result = CharArray(size) { pool[random.nextInt(pool.length)] }.concatToString()
        if (groups.all { group -> result.any { it in group } }) return result
    }
}

private val units = buildMap<String, Pair<String, BigDecimal>> {
    fun unit(kind: String, factor: String, names: String) {
        names.split(" ").forEach { put(it, kind to factor.toBigDecimal()) }
    }
    unit("m", "1", "metro metros m")
    unit("m", "1000", "km quilometros quilometro")
    unit("m", "1609.344", "milha milhas mi")
    unit("m", "0.01", "cm centimetros centimetro")
    unit("m", "0.0254", "polegadas polegada")
    unit("g", "1", "g gramas grama")
    unit("g", "1000", "kg quilos quilo quilogramas")
    unit("g", "453.59237", "lb libras libra")
    unit("s", "1", "segundos segundo s")
    unit("s", "60", "minutos minuto min")
    unit("s", "3600", "horas hora h")
    unit("s", "86400", "dia dias")
    unit("L", "1", "litros litro l")
    unit("L", "0.001", "ml mililitros")
    unit("B", "1", "b bytes byte")
    for ((i, prefix) in listOf("k", "m", "g", "t").withIndex()) {
        unit("B", 1000.toBigDecimal().pow(i + 1).toPlainString(), prefix + "b")
        unit("B", 1024.toBigDecimal().pow(i + 1).toPlainString(), prefix + "ib")
    }
}
private val mc = MathContext.DECIMAL128
private fun BigDecimal.over(other: BigDecimal) = divide(other, mc)
private fun BigDecimal.display(currency: Boolean = false): String {
    val text = if (currency) "R$ " + setScale(2, RoundingMode.HALF_UP).toPlainString()
        else setScale(10, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
    return text.replace('.', ',')
}
private fun convert(amount: BigDecimal, from: String, to: String): BigDecimal {
    val degrees = mapOf("celsius" to "c", "fahrenheit" to "f", "kelvin" to "k", "c" to "c", "f" to "f", "k" to "k")
    val offset = BigDecimal("273.15")
    val freezing = BigDecimal(32)
    val c = when (degrees[from]) {
        "c" -> amount
        "k" -> amount - offset
        "f" -> ((amount - freezing) * BigDecimal(5)).over(BigDecimal(9))
        else -> {
            val a = units.getValue(from)
            val b = units.getValue(to)
            require(a.first == b.first)
            return (amount * a.second).over(b.second)
        }
    }
    require(c >= -offset)
    return when (degrees[to]) {
        "c" -> c
        "k" -> c + offset
        "f" -> c * BigDecimal("1.8") + freezing
        else -> error("unidade")
    }
}

class Utility(private val clock: Clock = Clock.systemDefaultZone()) {
    fun answer(input: String, birth: LocalDate? = null): String? {
        val raw = normalize(input)
        if (raw.length > 400) return null
        val money = raw.contains("r$") || raw.contains("reais")
        val text = raw.replace(Regex("""^(?:quanto e|quanto fica|calcule|converter|converta|qual e a) """), "")
            .replace("r$ ", "").replace("r$", "").replace(" reais", "").replace(" por cento", "%")
            .replace(" graus ", " ").replace("°", "").replace(" %", "%")
        val n = """(-?\d{1,15}(?:[,.]\d{1,10})?)"""
        val today = LocalDate.now(clock)
        fun match(pattern: String) = Regex(pattern).matchEntire(text)?.groupValues
        fun List<String>.num(i: Int) = get(i).replace(',', '.').toBigDecimal()
        return try {
            match("$n% de $n")?.let { return (it.num(1) * it.num(2)).movePointLeft(2).display(money) }
            match("$n com $n% de (desconto|acrescimo|aumento)")?.let {
                val delta = (it.num(1) * it.num(2)).movePointLeft(2)
                return (if (it[3] == "desconto") it.num(1) - delta else it.num(1) + delta).display(money)
            }
            match("""$n *(mais|menos|vezes|dividido por|elevado a|[+*/x^×÷-]) *$n""")?.let {
                val a = it.num(1)
                val b = it.num(3)
                return when (it[2]) {
                    "mais", "+" -> a + b
                    "menos", "-" -> a - b
                    "vezes", "x", "*", "×" -> a * b
                    "^", "elevado a" -> {
                        val exponent = b.intValueExact()
                        require(exponent in -50..50)
                        a.pow(exponent, mc)
                    }
                    else -> a.over(b)
                }.display(money)
            }
            match("regra de tres:? $n (?:para )?$n (?:entao )?$n")?.let {
                return (it.num(2) * it.num(3)).over(it.num(1)).display()
            }
            match("raiz quadrada de $n")?.let {
                val value = it.num(1)
                require(value.signum() >= 0)
                return BigDecimal.valueOf(kotlin.math.sqrt(value.toDouble())).display()
            }
            if (text.startsWith("media de ") || text.startsWith("media aritmetica de ")) {
                val list = text.substringAfter(" de ").split(Regex(", |; | e | ")).map { item ->
                    require(Regex(n).matches(item))
                    item.replace(',', '.').toBigDecimal()
                }
                return list.reduce(BigDecimal::add).over(BigDecimal(list.size)).display(money)
            }
            match("quant[oa]s ([a-z]+) (?:sao|tem em) $n ([a-z]+)")?.let {
                return convert(it.num(2), it[3], it[1]).display() + " " + it[1]
            }
            match("$n *([a-z]+) (?:em|para) ([a-z]+)")?.let {
                return convert(it.num(1), it[2], it[3]).display() + " " + it[3]
            }
            match("""(?:que horas serao )?daqui a (.+)""")?.let {
                return LocalTime.now(clock).plusMinutes(requireNotNull(minutes(it[1])).toLong()).withSecond(0).withNano(0).toString()
            }
            match("""(\d{1,2}[:h]\d{2}) (mais|menos|\+|-) (.+)""")?.let {
                val delta = requireNotNull(minutes(it[3])).toLong()
                return clockTime(it[1]).plusMinutes(if (it[2] in listOf("-", "menos")) -delta else delta).toString()
            }
            if (text in listOf("minha idade", "quantos anos tenho", "quantos dias faltam para meu aniversario", "quantos dias faltam para o meu aniversario")) {
                birth ?: return "Cadastre sua data de nascimento no perfil."
                require(!birth.isAfter(today))
                if ("aniversario" !in text) return Period.between(birth, today).years.toString() + " anos"
                val next = birth.withYear(today.year)
                return ChronoUnit.DAYS.between(today, if (next < today) birth.withYear(today.year + 1) else next).toString() + " dias"
            }
            match("quantos meses se passaram desde ([a-z]+) de ([0-9]{4})")?.let {
                val month = "janeiro fevereiro marco abril maio junho julho agosto setembro outubro novembro dezembro".split(" ").indexOf(it[1]) + 1
                return ChronoUnit.MONTHS.between(YearMonth.of(it[2].toInt(), month), YearMonth.from(today)).toString() + " meses"
            }
            match("""(?:diferenca|quantos dias) entre ([\d/]+) e ([\d/]+)""")?.let {
                return kotlin.math.abs(ChronoUnit.DAYS.between(parseDate(it[1]), parseDate(it[2]))).toString() + " dias"
            }
            match("""(?:quantos dias faltam para|contagem regressiva para) ([\d/]+)""")?.let {
                return ChronoUnit.DAYS.between(today, parseDate(it[1])).toString() + " dias"
            }
            match("""sorteie (?:um numero )?(?:de|entre) (\d{1,8}) (?:a|e) (\d{1,8})""")?.let {
                val start = it[1].toInt()
                return (start + random.nextInt(it[2].toInt() - start + 1)).toString()
            }
            null
        } catch (_: RuntimeException) {
            "Confira os números, datas e unidades. Não foi possível calcular."
        }
    }
}
