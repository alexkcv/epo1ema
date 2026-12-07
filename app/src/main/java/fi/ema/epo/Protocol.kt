package fi.ema.epo

/**
 * The measurement protocol. If you change anything here that affects the data
 * (wording, timing rules), raise VERSION so the change is visible in the CSV.
 */
object Protocol {
    /** Stored with every prompt (CSV column protocol_version). */
    const val VERSION = 1

    // --- Measure: EPO-1 (Finnish), visual analogue scale 0–100 ---
    const val QUESTION =
        "Kuinka hyvin koet pärjääväsi tunteiden ja psyykkisen hyvinvoinnin suhteen tällä hetkellä?"
    const val ANCHOR_LOW = "Erittäin huonosti; en selviydy juuri lainkaan"
    const val ANCHOR_HIGH = "Erittäin hyvin; ei erityistä valittamista"
    const val NOTE_MAX_CHARS = 200

    // --- Sampling: stratified semi-random ---
    const val PROMPTS_PER_DAY = 5
    const val MIN_GAP_MINUTES = 60
    /** How long a prompt can be answered after it fires. */
    const val ANSWER_WINDOW_MINUTES = 30
    /** One reminder if still unanswered after this many minutes. */
    const val REMINDER_AFTER_MINUTES = 15

    /** Waking window must fit all prompts with the minimum gap, plus margin. */
    const val MIN_WAKING_WINDOW_MINUTES = 6 * 60

    const val DEFAULT_WAKE_START = 9 * 60   // 09:00
    const val DEFAULT_WAKE_END = 21 * 60    // 21:00
}
