package com.example.generation

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.example.data.model.GeneratedImageItem
import com.example.data.model.ImageAspectRatio
import com.example.data.model.ImageStylePreset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlin.random.Random

class AiImageGenerator(private val context: Context) {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    suspend fun generateImage(
        prompt: String,
        style: ImageStylePreset,
        aspectRatio: ImageAspectRatio
    ): Result<GeneratedImageItem> = withContext(Dispatchers.IO) {
        try {
            val fullPrompt = "${prompt.trim()}${style.promptSuffix}"
            val encodedPrompt = URLEncoder.encode(fullPrompt, "UTF-8")

            val (width, height) = when (aspectRatio) {
                ImageAspectRatio.SQUARE -> Pair(1024, 1024)
                ImageAspectRatio.PORTRAIT -> Pair(768, 1344)
                ImageAspectRatio.LANDSCAPE -> Pair(1344, 768)
                ImageAspectRatio.STANDARD -> Pair(1024, 768)
            }

            val seed = Random.nextInt(1, 999999)
            // Real, working zero-key Flux generation endpoint
            val imageUrl = "https://image.pollinations.ai/prompt/$encodedPrompt?width=$width&height=$height&seed=$seed&nologo=true&enhance=true&model=flux"

            val item = GeneratedImageItem(
                prompt = prompt,
                style = style,
                aspectRatio = aspectRatio,
                imageUrl = imageUrl
            )

            Result.success(item)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun downloadAndSaveImageToGallery(imageUrl: String, title: String): Result<Uri> = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder().url(imageUrl).build()
            val response = httpClient.newCall(request).execute()

            if (!response.isSuccessful) {
                return@withContext Result.failure(Exception("Failed to download image: ${response.code}"))
            }

            val bytes = response.body?.bytes() ?: return@withContext Result.failure(Exception("Empty image data"))
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                ?: return@withContext Result.failure(Exception("Could not decode image bitmap"))

            val filename = "TARA_AI_${System.currentTimeMillis()}.jpg"

            var savedUri: Uri? = null

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val contentValues = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, filename)
                    put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/TaraAI")
                }
                val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, contentValues)
                if (uri != null) {
                    context.contentResolver.openOutputStream(uri)?.use { stream ->
                        bitmap.compress(Bitmap.CompressFormat.JPEG, 95, stream)
                    }
                    savedUri = uri
                }
            } else {
                val imagesDir = File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES), "TaraAI")
                if (!imagesDir.exists()) imagesDir.mkdirs()
                val imageFile = File(imagesDir, filename)
                FileOutputStream(imageFile).use { stream ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 95, stream)
                }
                savedUri = Uri.fromFile(imageFile)
            }

            if (savedUri != null) {
                Result.success(savedUri)
            } else {
                Result.failure(Exception("Failed to store image in device storage"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
