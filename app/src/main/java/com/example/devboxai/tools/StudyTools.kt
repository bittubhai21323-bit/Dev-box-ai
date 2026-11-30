package com.example.devboxai.tools

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.pow

/**
 * College assignment + office work tools.
 */
object StudyTools {

    // ---------- AI Prompt Builders ----------
    fun aiPrompt(type: String, input: String): String = when (type) {
        "assignment" -> "Ek college assignment likho is topic par: \"$input\". Format: Title, Introduction, main points (headings ke saath), Conclusion. Aasan bhasha me, lagbhag 400-500 words. Sirf assignment ka text do, koi extra baat nahi."
        "essay" -> "Ek essay likho is topic par: \"$input\". Introduction, 3-4 paragraphs, Conclusion. Lagbhag 300-400 words. Sirf essay ka text do."
        "letter" -> "Ek formal letter/application likho: \"$input\". Proper format rakho — To, Subject, Respected Sir/Madam, body, Yours faithfully, naam ki jagah [Your Name] likho. Sirf letter ka text do."
        "email" -> "Ek professional email likho: \"$input\". Subject line, greeting, saaf body, closing. Sirf email ka text do."
        "resume" -> "Resume ke liye professional points banao is jaankari se: \"$input\". Sections: Summary, Skills, Experience, Education. Bullet points me. Sirf resume ka text do."
        "summary" -> "Is text ka chhota sa summary banao (5-7 lines me, main points ke saath):\n\n$input"
        "translate_en" -> "Translate this Hindi/Hinglish text into proper English. Sirf translation do:\n\n$input"
        "translate_hi" -> "Is English text ko Hindi (Devanagari) me translate karo. Sirf translation do:\n\n$input"
        "grammar" -> "Is text ki grammar aur spelling theek karke do. Sirf corrected text do, koi explanation nahi:\n\n$input"
        "paraphrase" -> "Is text ko apne shabdon me dobara likho (matlab wahi rahe, shabd badal jayein):\n\n$input"
        else -> input
    }

    // ---------- Text -> PDF ----------
    suspend fun textToPdf(context: Context, title: String, text: String): File? = withContext(Dispatchers.IO) {
        try {
            val doc = PdfDocument()
            val paint = Paint().apply { textSize = 12f }
            val titlePaint = Paint().apply { textSize = 18f; isFakeBoldText = true }
            val pageWidth = 595; val pageHeight = 842
            val margin = 40f
            val maxWidth = pageWidth - margin * 2
            val lineHeight = 17f

            // Word-wrap
            val lines = mutableListOf<String>()
            for (para in text.split("\n")) {
                if (para.isBlank()) { lines.add(""); continue }
                var current = ""
                for (word in para.split(" ")) {
                    val test = if (current.isEmpty()) word else "$current $word"
                    if (paint.measureText(test) > maxWidth) {
                        lines.add(current); current = word
                    } else current = test
                }
                if (current.isNotEmpty()) lines.add(current)
            }

            var pageNum = 1
            var idx = 0
            var firstPage = true
            while (idx < lines.size || firstPage) {
                val page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
                val canvas = page.canvas
                var y = margin + 20f
                if (firstPage && title.isNotBlank()) {
                    canvas.drawText(title, margin, y, titlePaint)
                    y += 30f
                }
                while (idx < lines.size && y < pageHeight - margin) {
                    canvas.drawText(lines[idx], margin, y, paint)
                    y += lineHeight
                    idx++
                }
                doc.finishPage(page)
                pageNum++
                firstPage = false
                if (idx >= lines.size) break
            }

            val dir = File(context.getExternalFilesDir(null), "DevBoxDocs").apply { mkdirs() }
            val safeTitle = title.ifBlank { "document" }.replace(Regex("[^A-Za-z0-9 _-]"), "").trim().ifBlank { "document" }
            val file = File(dir, "$safeTitle.pdf")
            FileOutputStream(file).use { doc.writeTo(it) }
            doc.close()
            file
        } catch (e: Exception) {
            null
        }
    }

    // ---------- Images -> PDF ----------
    suspend fun imagesToPdf(context: Context, uris: List<Uri>): File? = withContext(Dispatchers.IO) {
        try {
            if (uris.isEmpty()) return@withContext null
            val doc = PdfDocument()
            val pageWidth = 595; val pageHeight = 842
            uris.forEachIndexed { i, uri ->
                val bmp = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                    ?: return@forEachIndexed
                val page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, i + 1).create())
                val scale = minOf(pageWidth.toFloat() / bmp.width, pageHeight.toFloat() / bmp.height)
                val w = bmp.width * scale; val h = bmp.height * scale
                val left = (pageWidth - w) / 2; val top = (pageHeight - h) / 2
                val scaled = Bitmap.createScaledBitmap(bmp, w.toInt().coerceAtLeast(1), h.toInt().coerceAtLeast(1), true)
                page.canvas.drawBitmap(scaled, left, top, null)
                doc.finishPage(page)
            }
            val dir = File(context.getExternalFilesDir(null), "DevBoxDocs").apply { mkdirs() }
            val file = File(dir, "images_${System.currentTimeMillis() % 100000}.pdf")
            FileOutputStream(file).use { doc.writeTo(it) }
            doc.close()
            file
        } catch (e: Exception) {
            null
        }
    }

    // ---------- Image Compressor ----------
    suspend fun compressImage(context: Context, uri: Uri, quality: Int): String = withContext(Dispatchers.IO) {
        try {
            val bmp = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                ?: return@withContext "Photo khul nahi payi"
            val dir = File(context.getExternalFilesDir(null), "DevBoxDocs").apply { mkdirs() }
            val file = File(dir, "compressed_${System.currentTimeMillis() % 100000}.jpg")
            FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(10, 100), it) }
            "✓ Save ho gaya: ${file.name} (${file.length() / 1024} KB)\nFolder: Android/data/com.example.devboxai/files/DevBoxDocs"
        } catch (e: Exception) {
            "Error: ${e.message}"
        }
    }

    // ---------- Share ----------
    fun shareFile(context: Context, file: File, mime: String) {
        try {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Share karo"))
        } catch (_: Exception) {}
    }

    // ---------- Calculators ----------
    fun emi(principal: Double, annualRate: Double, months: Int): String {
        if (principal <= 0 || months <= 0) return "Amount aur months sahi do"
        val r = annualRate / 12 / 100
        val emi = if (r == 0.0) principal / months
                  else principal * r * (1 + r).pow(months) / ((1 + r).pow(months) - 1)
        val total = emi * months
        return "Monthly EMI: ₹${"%.0f".format(emi)}\nTotal dena: ₹${"%.0f".format(total)}\nTotal interest: ₹${"%.0f".format(total - principal)}"
    }

    fun gst(amount: Double, rate: Double, inclusive: Boolean): String {
        return if (inclusive) {
            val base = amount * 100 / (100 + rate)
            "GST ke bina: ₹${"%.2f".format(base)}\nGST (${rate}%): ₹${"%.2f".format(amount - base)}\nTotal: ₹${"%.2f".format(amount)}"
        } else {
            val tax = amount * rate / 100
            "Amount: ₹${"%.2f".format(amount)}\nGST (${rate}%): ₹${"%.2f".format(tax)}\nTotal: ₹${"%.2f".format(amount + tax)}"
        }
    }

    fun percentage(part: Double, total: Double): String {
        if (total == 0.0) return "Total 0 nahi ho sakta"
        return "${"%.2f".format(part * 100 / total)}%"
    }

    fun age(dob: String): String {
        return try {
            val fmt = SimpleDateFormat("dd/MM/yyyy", Locale.US)
            val birth = Calendar.getInstance().apply { time = fmt.parse(dob.trim())!! }
            val now = Calendar.getInstance()
            var years = now.get(Calendar.YEAR) - birth.get(Calendar.YEAR)
            var months = now.get(Calendar.MONTH) - birth.get(Calendar.MONTH)
            var days = now.get(Calendar.DAY_OF_MONTH) - birth.get(Calendar.DAY_OF_MONTH)
            if (days < 0) { months--; days += 30 }
            if (months < 0) { years--; months += 12 }
            "Umar: $years saal, $months mahine, $days din"
        } catch (e: Exception) {
            "Date is format me do: DD/MM/YYYY (jaise 15/08/2005)"
        }
    }

    fun dateDiff(from: String, to: String): String {
        return try {
            val fmt = SimpleDateFormat("dd/MM/yyyy", Locale.US)
            val d1 = fmt.parse(from.trim())!!.time
            val d2 = fmt.parse(to.trim())!!.time
            val days = kotlin.math.abs(d2 - d1) / (1000 * 60 * 60 * 24)
            "Fark: $days din (lagbhag ${days / 30} mahine, ${days / 365} saal)"
        } catch (e: Exception) {
            "Date is format me do: DD/MM/YYYY"
        }
    }

    // ---------- Unit Converter ----------
    fun convertUnit(value: Double, from: String, to: String): String {
        // Length (meter base)
        val length = mapOf("mm" to 0.001, "cm" to 0.01, "m" to 1.0, "km" to 1000.0, "inch" to 0.0254, "foot" to 0.3048)
        val weight = mapOf("g" to 0.001, "kg" to 1.0, "ton" to 1000.0, "pound" to 0.4536)
        return when {
            from in length && to in length ->
                "$value $from = ${"%.4f".format(value * length[from]!! / length[to]!!)} $to"
            from in weight && to in weight ->
                "$value $from = ${"%.4f".format(value * weight[from]!! / weight[to]!!)} $to"
            from == "C" && to == "F" -> "$value °C = ${"%.1f".format(value * 9 / 5 + 32)} °F"
            from == "F" && to == "C" -> "$value °F = ${"%.1f".format((value - 32) * 5 / 9)} °C"
            else -> "Ye conversion nahi hota (length: mm/cm/m/km/inch/foot, weight: g/kg/ton/pound, temp: C/F)"
        }
    }
}
