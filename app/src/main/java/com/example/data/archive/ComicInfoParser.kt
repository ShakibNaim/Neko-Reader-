package com.example.data.archive

import android.util.Xml
import com.example.data.model.ComicMetadata
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream

object ComicInfoParser {

    fun parse(xmlBytes: ByteArray): ComicMetadata? {
        return runCatching {
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")

            var series: String? = null
            var number: String? = null
            var volume: String? = null
            var title: String? = null
            var writer: String? = null
            var manga: String? = null

            var eventType = parser.eventType
            var currentTag: String? = null

            while (eventType != XmlPullParser.END_DOCUMENT) {
                when (eventType) {
                    XmlPullParser.START_TAG -> currentTag = parser.name
                    XmlPullParser.TEXT -> {
                        val text = parser.text?.trim().orEmpty()
                        if (text.isNotEmpty()) {
                            when (currentTag?.lowercase()) {
                                "series" -> if (series == null) series = text
                                "number" -> if (number == null) number = text
                                "volume" -> if (volume == null) volume = text
                                "title" -> if (title == null) title = text
                                "writer" -> if (writer == null) writer = text
                                "manga" -> if (manga == null) manga = text
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> currentTag = null
                }
                eventType = parser.next()
            }

            val isRtl = when (manga?.lowercase()) {
                "yes", "yesandrighttoleft" -> true
                "no" -> false
                else -> null
            }

            if (series == null && number == null && volume == null && title == null && writer == null && isRtl == null) {
                null
            } else {
                ComicMetadata(
                    series = series,
                    number = number,
                    volume = volume,
                    title = title,
                    writer = writer,
                    isMangaRtl = isRtl
                )
            }
        }.getOrNull()
    }
}
