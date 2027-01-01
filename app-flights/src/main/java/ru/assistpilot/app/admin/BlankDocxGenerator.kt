package ru.assistpilot.app.admin

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Генератор DOCX без внешних библиотек: минимальный OOXML-пакет (документ + таблица + опциональное фото).
 * Чистый JVM-код (тестируется без Android); фото — JPEG-байты, встроенные в word/media/photo.jpg.
 */
object BlankDocxWriter {
    fun xmlEscape(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")

    fun buildBytes(
        title: String,
        subtitle: String,
        rows: List<BlankValue>,
        note: String = "",
        photoJpeg: ByteArray? = null,
    ): ByteArray {
        val contentTypes = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
<Default Extension="xml" ContentType="application/xml"/>
<Default Extension="jpg" ContentType="image/jpeg"/>
<Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
</Types>"""
        val rootRels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>"""
        val docRels = if (photoJpeg != null) {
            """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="media/photo.jpg"/>
</Relationships>"""
        } else {
            """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"/>"""
        }

        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append("""<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main" """)
        sb.append("""xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" """)
        sb.append("""xmlns:wp="http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing" """)
        sb.append("""xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" """)
        sb.append("""xmlns:pic="http://schemas.openxmlformats.org/drawingml/2006/picture"><w:body>""")

        fun paragraph(text: String, bold: Boolean = false, sizeHalfPoints: Int = 24) {
            sb.append("""<w:p><w:r><w:rPr>""")
            if (bold) sb.append("""<w:b/>""")
            sb.append("""<w:sz w:val="$sizeHalfPoints"/><w:szCs w:val="$sizeHalfPoints"/></w:rPr>""")
            sb.append("""<w:t xml:space="preserve">${xmlEscape(text)}</w:t></w:r></w:p>""")
        }

        paragraph(title, bold = true, sizeHalfPoints = 30)
        if (subtitle.isNotBlank()) paragraph(subtitle, sizeHalfPoints = 20)

        sb.append("""<w:tbl><w:tblPr><w:tblW w:w="0" w:type="auto"/><w:tblBorders>""")
        for (edge in listOf("top", "left", "bottom", "right", "insideH", "insideV")) {
            sb.append("""<w:$edge w:val="single" w:sz="4" w:space="0" w:color="808080"/>""")
        }
        sb.append("""</w:tblBorders></w:tblPr>""")
        for (row in rows) {
            sb.append("<w:tr>")
            sb.append("""<w:tc><w:tcPr><w:tcW w:w="2600" w:type="dxa"/></w:tcPr><w:p><w:r><w:rPr><w:b/></w:rPr><w:t xml:space="preserve">${xmlEscape(row.label)}</w:t></w:r></w:p></w:tc>""")
            sb.append("""<w:tc><w:tcPr><w:tcW w:w="6000" w:type="dxa"/></w:tcPr><w:p><w:r><w:t xml:space="preserve">${xmlEscape(row.value)}</w:t></w:r></w:p></w:tc>""")
            sb.append("</w:tr>")
        }
        sb.append("</w:tbl>")

        if (photoJpeg != null) {
            val cx = 1800000L // 5 cm
            val cy = 1350000L // 3.75 cm
            sb.append("""<w:p><w:r><w:drawing><wp:inline distT="0" distB="0" distL="0" distR="0">""")
            sb.append("""<wp:extent cx="$cx" cy="$cy"/><wp:docPr id="1" name="Фото БВС"/>""")
            sb.append("""<a:graphic><a:graphicData uri="http://schemas.openxmlformats.org/drawingml/2006/picture"><pic:pic>""")
            sb.append("""<pic:nvPicPr><pic:cNvPr id="0" name="photo.jpg"/><pic:cNvPicPr/></pic:nvPicPr>""")
            sb.append("""<pic:blipFill><a:blip r:embed="rId1"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill>""")
            sb.append("""<pic:spPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="$cx" cy="$cy"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom></pic:spPr>""")
            sb.append("""</pic:pic></a:graphicData></a:graphic></wp:inline></w:drawing></w:r></w:p>""")
        }
        if (note.isNotBlank()) paragraph(note, sizeHalfPoints = 18)
        paragraph("Документ подготовлен приложением «Ассистент пилота»; не заменяет официальную проверку и не представляет интересы заявителя.", sizeHalfPoints = 16)
        sb.append("""<w:sectPr><w:pgSz w:w="11906" w:h="16838"/><w:pgMar w:top="1134" w:right="1134" w:bottom="1134" w:left="1134"/></w:sectPr>""")
        sb.append("</w:body></w:document>")

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zip ->
            fun put(name: String, bytes: ByteArray) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
            put("[Content_Types].xml", contentTypes.toByteArray(Charsets.UTF_8))
            put("_rels/.rels", rootRels.toByteArray(Charsets.UTF_8))
            put("word/document.xml", sb.toString().toByteArray(Charsets.UTF_8))
            put("word/_rels/document.xml.rels", docRels.toByteArray(Charsets.UTF_8))
            if (photoJpeg != null) put("word/media/photo.jpg", photoJpeg)
        }
        return baos.toByteArray()
    }
}
