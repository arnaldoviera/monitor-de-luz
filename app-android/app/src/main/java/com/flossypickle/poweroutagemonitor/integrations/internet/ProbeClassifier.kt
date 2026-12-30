package com.flossypickle.poweroutagemonitor.integrations.internet

import com.flossypickle.poweroutagemonitor.integrations.internet.InternetCheckPolicy.Result

/** Pure reading of what the probes saw. */
internal object ProbeClassifier {
    /** Plain HTTP on purpose: it is the only way to see a provider page instead of the answer. */
    const val PLAIN_HOST = "connectivitycheck.gstatic.com"
    const val PLAIN_PATH = "/generate_204"
    const val SECURE_URL = "https://www.cloudflare.com/cdn-cgi/trace"
    private const val SECURE_MARKER = "h=www.cloudflare.com"

    /** Reads "HTTP/1.1 204 No Content"; null when the answer is not HTTP at all. */
    fun statusOf(statusLine: String?): Int? =
        Regex("""HTTP/\d(?:\.\d)? (\d{3})(?: .*)?""").matchEntire(statusLine.orEmpty().trim())
            ?.groupValues?.get(1)?.toInt()

    /** [status] is null when the request could not be completed at all. */
    fun plain(status: Int?): Result = when (status) {
        null -> Result.NO_INTERNET
        204 -> Result.OK
        // A provider's top-up or sign-in page answers 200 or a redirect.
        else -> Result.PORTAL
    }

    fun secure(status: Int?, body: String?): Result = when {
        status == null -> Result.NO_INTERNET
        status == 200 && body?.contains(SECURE_MARKER) == true -> Result.OK
        else -> Result.PORTAL
    }

    /** Home internet is down only when every destination fails; one slow site is not an outage. */
    fun wifi(readings: List<Result>): Result = when {
        readings.isEmpty() -> Result.NO_NETWORK
        Result.OK in readings -> Result.OK
        Result.PORTAL in readings -> Result.PORTAL
        else -> Result.NO_INTERNET
    }

    /**
     * What matters for the SIM is whether a mail can leave through it. Some carriers answer the
     * usual web test even without credit, so reaching the mail server is the deciding proof.
     */
    fun sim(web: Result, mailServerReached: Boolean): Result = when {
        mailServerReached -> Result.OK
        web == Result.OK || web == Result.PORTAL -> Result.PORTAL
        else -> Result.NO_INTERNET
    }
}
