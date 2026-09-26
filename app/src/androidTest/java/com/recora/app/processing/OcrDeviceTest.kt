package com.recora.app.processing

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class OcrDeviceTest {
    @Test
    fun extractsTextFromImageOnDevice() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val bitmap = Bitmap.createBitmap(720, 480, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 64f
        }
        canvas.drawText("RTX 4060", 40f, 160f, paint)
        canvas.drawText("Price 1299", 40f, 300f, paint)

        val imageFile = File(context.cacheDir, "ocr-device-test.png")
        imageFile.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }

        val result = OcrTextExtractor(context).extractText(Uri.fromFile(imageFile))

        assertTrue("OCR failed: ${result.exceptionOrNull()}", result.isSuccess)
        val text = result.getOrThrow()
        assertTrue("OCR text missing expected tokens: $text", text.contains("4060") && text.contains("1299"))

        imageFile.delete()
        bitmap.recycle()
    }
}
