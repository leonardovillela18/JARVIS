package br.com.jarvis.communication

import java.text.Normalizer

fun fold(text: String) = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
    .replace(Regex("\\p{M}+"), "").trim().trimEnd('.', '?', '!')

private val sensitive = Regex("""\d(?:[\s.-]*\d){3}|senha|passcode|password|passwort|verification|security code|access code|one.time|credit card|debit card|bank|autentic|verifica|token|codigo|otp|pin\b|pix\b|banc|cartao|transacao|pagamento|transferencia|saldo|fatura|compra aprovada|login|chave|security|recovery|https?://|[a-z0-9_/-]{24}""")
fun safe(text: String) = !sensitive.containsMatchIn(fold(text))
fun permitted(pkg: String, allowed: Set<String>) = pkg in allowed &&
    !Regex("bank|banc|auth|wallet|sicoob|sicredi|pagbank|bitwarden|keepass|1password|lastpass|dashlane|safra|com.bb.android|neon|nu.production|iti.itau|br.com.original|bs2|santander|br.com.c6|br.com.inter|br.com.next|nubank|itau|santander|caixa|picpay|mercadopago|paypal|bradesco|c6bank|intermedium|password|otp|passkey|seguranca|pagseguro").containsMatchIn(pkg.lowercase())

data class Notice(val key: String, val pkg: String, val sender: String, val body: String, val at: Long,
                  val category: String, val important: Boolean)
fun priority(sender:String, configured:String) = sender.isNotBlank() && fold(sender) in configured.split(',').map(::fold)
fun notices(rows: List<Notice>, allowed: Set<String>, since: Long, query: String = "") =
    rows.sortedByDescending { it.at }.distinctBy { it.key }.filter {
        permitted(it.pkg, allowed) && it.at >= since && safe(it.sender + " " + it.body) &&
            fold(query) in fold(it.sender+" "+it.pkg+" "+it.body+" "+it.category)
    }

fun summary(rows: List<Notice>) = if (rows.isEmpty()) "Nenhuma prévia autorizada disponível." else
    "Prévias disponíveis (${rows.size}) • " + rows.groupBy { it.pkg }.entries.joinToString(" • ") { (pkg, group) ->
        "$pkg (${group.size}) " + group.groupingBy { it.sender }.eachCount().entries.take(6).joinToString { "${it.key} × ${it.value}" }
    }

data class Person(val id: Long, val name: String, val number: String)
fun matches(people: List<Person>, name: String): List<Person> {
    val key = fold(name)
    return people.filter { fold(it.name) == key || fold(it.name).startsWith("$key ") }
        .distinctBy { it.id to it.number }
}
fun whatsapp(number: String): String {
    val digits = number.filter(Char::isDigit)
    require(number.matches(Regex("\\+?[0-9 ()-]+")))
    val full = when {
        number.startsWith("+") -> digits
        digits.length in 10..11 -> "55$digits"
        digits.startsWith("55") && digits.length in 12..13 -> digits
        else -> error("Número internacional necessário")
    }
    require(full.matches(Regex("[1-9][0-9]{8,14}")))
    return full
}
