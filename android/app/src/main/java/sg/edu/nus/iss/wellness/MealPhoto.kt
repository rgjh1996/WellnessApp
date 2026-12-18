package sg.edu.nus.iss.wellness                                                                 // Keep image processing separate from the form.

import android.content.ContentResolver                                                          // Open the selected image without a storage permission.
import android.graphics.Bitmap                                                                  // Hold only a small preview in memory.
import android.graphics.BitmapFactory                                                           // Inspect the size before decoding.
import android.graphics.Matrix                                                                  // Apply the camera orientation.
import android.net.Uri                                                                          // Support camera and picker content URIs.
import android.util.Base64                                                                      // Encode the JPEG for the API.
import androidx.exifinterface.media.ExifInterface                                               // Handle orientation on older phones.
import java.io.ByteArrayOutputStream                                                            // Collect compressed pixels in memory.

object MealPhoto {                                                                              // Author: ryan. Run both functions on Dispatchers.IO.
    private const val MAX_SIDE = 768                                                            // Limit memory and the upload size.

    fun read(resolver: ContentResolver, uri: Uri): Bitmap {                                     // Read a camera or gallery photo.
        fun open() = requireNotNull(resolver.openInputStream(uri)) {                            // Reopen for each pass.
            "Cannot open this image."                                                           // Explain inaccessible content.
        }                                                                                       // Return a new stream.
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }               // First read the dimensions only.
        open().use { BitmapFactory.decodeStream(it, null, options) }                            // Close the stream after inspecting the file.
        val side = maxOf(options.outWidth, options.outHeight)                                   // Find the longer dimension.
        require(side > 0) { "Choose a readable photo." }                                        // Reject a missing or invalid image.
        options.inSampleSize = 1                                                                // Start with the full image before sampling.
        while (side / options.inSampleSize >= MAX_SIDE * 2) options.inSampleSize *= 2           // Keep the sampled image within twice the target size.
        options.inJustDecodeBounds = false                                                      // Decode actual pixels on the second pass.
        val image = open().use { BitmapFactory.decodeStream(it, null, options) }                // Decode the reduced image.
        requireNotNull(image) { "Cannot read this photo. Try a JPEG." }                         // Show a useful error for unsupported files.
        val orientation = try {                                                                 // Some files have no EXIF metadata.
            open().use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }  // Default to upright.
        } catch (_: java.io.IOException) { 1 }                                                  // A readable image can still be used without EXIF.
        val scale = minOf(1f, MAX_SIDE.toFloat() / maxOf(image.width, image.height))            // Keep small images at their actual size.
        val transform = Matrix().apply {                                                        // Apply scaling and rotation together.
            setScale(scale, scale)                                                              // Preserve the aspect ratio.
            when (orientation) {                                                                // EXIF encodes eight possible camera orientations.
                3, 4 -> postRotate(180f)                                                        // Upside-down image.
                5, 6 -> postRotate(90f)                                                         // Portrait image.
                7, 8 -> postRotate(270f)                                                        // Reverse portrait image.
            }                                                                                   // The other orientations need no rotation.
            if (orientation in listOf(2, 4, 5, 7)) postScale(-1f, 1f)                           // Correct mirrored images.
        }                                                                                       // Finish the transformation.
        return Bitmap.createBitmap(image, 0, 0, image.width, image.height, transform, true)     // Use these same pixels for preview and upload.
    }                                                                                           // End photo preparation.

    fun encode(image: Bitmap): String {                                                         // Prepare the reviewed photo for the estimate request.
        val bytes = ByteArrayOutputStream()                                                     // Create a fresh buffer for this request.
        check(image.compress(Bitmap.CompressFormat.JPEG, 85, bytes)) {                          // Encode a small JPEG.
            "Could not prepare this photo."                                                     // Explain encoding failure.
        }                                                                                       // Only send a valid preview.
        return Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP)                       // Send standard Base64 without a data URL prefix.
    }                                                                                           // End encoding.
}                                                                                               // End photo helper.
