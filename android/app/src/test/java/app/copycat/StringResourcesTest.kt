package app.copycat

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Test
import org.w3c.dom.Element

class StringResourcesTest {
    private val placeholder = Regex("""%(?:\d+\$)?[\d.]*[a-zA-Z]""")

    private fun read(directory: String): Map<String, List<String>> {
        val file = File("src/main/res/$directory/strings.xml")
        val children = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement.childNodes
        return buildMap {
            for (i in 0 until children.length) {
                val element = children.item(i) as? Element ?: continue
                val key = element.tagName + "/" + element.getAttribute("name")
                val items = element.getElementsByTagName("item")
                val texts = if (items.length == 0) listOf(element.textContent) else List(items.length) { items.item(it).textContent }
                val formats = texts.map { text -> placeholder.findAll(text).map { it.value }.sorted().toList() }
                formats.forEach { assertEquals(key, formats.first(), it) }
                put(key, formats.first())
            }
        }
    }

    @Test fun translationsMatch() {
        val english = read("values")
        val chinese = read("values-zh")
        assertEquals(english.keys, chinese.keys)
        english.forEach { (key, format) -> assertEquals(key, format, chinese[key]) }
    }
}
