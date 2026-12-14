package coredevices.coreapp

internal class PendingUrls {
    private val urls = mutableListOf<String>()

    fun add(url: String) {
        urls.add(url)
    }

    fun isEmpty(): Boolean = urls.isEmpty()

    fun drain(): List<String> {
        val result = urls.toList()
        urls.clear()
        return result
    }
}
