class HuntLog(private val capacity: Int = 4) {
    private val entries = arrayListOf<String>()

    fun record(message: String) {
        if (message.isBlank()) return
        entries += message
        while (entries.size > capacity) entries.removeAt(0)
    }

    fun lines(): List<String> = entries.toList()
}
