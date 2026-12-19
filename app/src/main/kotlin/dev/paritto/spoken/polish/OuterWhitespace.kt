package dev.paritto.spoken.polish

/**
 * 元の文の前後の空白・改行を、整形結果に付け直す。
 * 選択範囲の末尾の改行が消えて、次の行とつながるのを防ぐため（置き換えのときだけ使う）。
 */
fun restoreOuterWhitespace(original: String, polished: String): String {
    val leading = original.takeWhile { it.isWhitespace() }
    val trailing = original.takeLastWhile { it.isWhitespace() }
    return leading + polished.trim() + trailing
}
