package dev.paritto.spoken.polish

sealed interface PolishError {
    data object MissingKey : PolishError
    /** 保存したキーを復号できなかった */
    data object KeyUnreadable : PolishError
    data object InvalidKey : PolishError
    data object InsufficientCredit : PolishError
    data object Forbidden : PolishError
    data object RateLimited : PolishError
    data object ProviderUnavailable : PolishError
    data object Timeout : PolishError
    data object Network : PolishError
    /** 出力の上限で切れた。途中までの文は使わない */
    data object Truncated : PolishError
    data object EmptyResult : PolishError
    data object BadResponse : PolishError
    /** [message] は表示してよいもの（200文字以内で、API キーは伏せ済み） */
    data class Other(val code: Int?, val message: String?) : PolishError
}

sealed interface PolishResult {
    data class Success(val text: String) : PolishResult
    data class Failure(val error: PolishError) : PolishResult
}
