package ai.opencode.feature.session

/** Bounded VT transcript with cursor/erase handling and split escape-sequence buffering. */
data class GravityTerminalDocument(
    val lines: List<String> = listOf(""),
    val row: Int = 0,
    val column: Int = 0,
    val pending: String = "",
) {
    val text: String get() = lines.joinToString("\n")
    fun append(chunk: String): GravityTerminalDocument {
        val lines = lines.toMutableList()
        var row = row.coerceIn(0,lines.lastIndex)
        var column = column
        val input = pending + chunk
        var i = 0
        var nextPending = ""
        fun ensure() { while(lines.size <= row) lines.add("") }
        while(i < input.length) {
            val c = input[i++]
            if(c == '\u001b') {
                val start=i-1
                if(i==input.length) { nextPending=input.substring(start);break }
                when(input[i++]) {
                    '[' -> {
                        val paramsStart=i
                        while(i<input.length && input[i] !in '@'..'~') i++
                        if(i==input.length) { nextPending=input.substring(start).takeLast(512);break }
                        val params=input.substring(paramsStart,i).trimStart('?').split(';').map { it.toIntOrNull() ?: 0 }
                        val n=params.firstOrNull()?.takeIf { it>0 } ?: 1
                        when(input[i++]) {
                            'A' -> row=(row-n).coerceAtLeast(0)
                            'B' -> row=(row+n).coerceAtMost(lines.size+100)
                            'C' -> column=(column+n).coerceAtMost(500)
                            'D' -> column=(column-n).coerceAtLeast(0)
                            'G' -> column=(n-1).coerceIn(0,500)
                            'H','f' -> { row=(n-1).coerceIn(0,100);column=((params.getOrNull(1) ?: 1)-1).coerceIn(0,500) }
                            'J' -> if(params.firstOrNull() in listOf(2,3)) { lines.clear();lines.add("");row=0;column=0 }
                            'K' -> { ensure();lines[row]=when(params.firstOrNull()) { 1 -> " ".repeat(column.coerceAtMost(500))+lines[row].drop(column);2 -> "";else -> lines[row].take(column) } }
                        }
                    }
                    ']' -> { while(i<input.length && input[i]!='\u0007' && !(input[i]=='\u001b' && input.getOrNull(i+1)=='\\')) i++;if(i==input.length) { nextPending=input.substring(start).takeLast(512);break };i+=if(input[i]=='\u0007')1 else 2 }
                }
                continue
            }
            when(c) {
                '\r' -> column=0
                '\n' -> { row++;ensure() }
                '\b' -> column=(column-1).coerceAtLeast(0)
                '\t' -> column=((column/8+1)*8).coerceAtMost(500)
                else -> if(c>=' ' && c!='\u007f') {
                    ensure()
                    val line=lines[row].padEnd(column,' ')
                    lines[row]=line.take(column)+c+line.drop(column+1)
                    column=(column+1).coerceAtMost(500)
                }
            }
            if(lines.size>600) { val remove=lines.size-600;repeat(remove) {lines.removeAt(0)};row=(row-remove).coerceAtLeast(0) }
        }
        return GravityTerminalDocument(lines,row,column,nextPending)
    }
}
