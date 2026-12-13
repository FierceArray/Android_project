package com.findme

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pets
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.findme.ui.theme.AppDimens
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object PhotoAttachmentStorage {
    private const val MAX_ATTACHMENT_BYTES = 5 * 1024 * 1024
    private const val MAX_DIMENSION_PX = 8192

    fun readLimited(input: InputStream, maxBytes: Int = MAX_ATTACHMENT_BYTES): ByteArray {
        val buffer = ByteArray(8 * 1024)
        val output = ByteArrayOutputStream()
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read == -1) break
            total += read
            if (total > maxBytes) {
                throw IOException("Attachment exceeds maximum allowed size")
            }
            output.write(buffer, 0, read)
        }
        if (total == 0) {
            throw IOException("Empty attachment file")
        }
        return output.toByteArray()
    }

    suspend fun readAttachment(context: Context, uri: Uri): ByteArray =
        withContext(Dispatchers.IO) {
            require(uri.scheme == ContentResolver.SCHEME_CONTENT)
            val resolver = context.contentResolver
            resolver.openInputStream(uri)?.use { input ->
                readLimited(input, maxBytes = MAX_ATTACHMENT_BYTES)
            } ?: throw IOException("Could not open attachment")
        }

    suspend fun importLostItemPhoto(context: Context, uri: Uri): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val bytes = readAttachment(context, uri)
                val boundsOptions = BitmapFactory.Options().apply {
                    inJustDecodeBounds = true
                }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOptions)
                if (boundsOptions.outWidth <= 0 || boundsOptions.outHeight <= 0) {
                    throw IOException("Selected file is not a valid image")
                }
                if (boundsOptions.outWidth > MAX_DIMENSION_PX || boundsOptions.outHeight > MAX_DIMENSION_PX) {
                    throw IOException("Image resolution is too large")
                }

                val targetDir = File(context.filesDir, "attachments").apply { mkdirs() }
                val destFile = File(targetDir, "lost_photo_${System.currentTimeMillis()}.jpg")
                destFile.writeBytes(bytes)
                destFile.absolutePath
            }
        }

    private fun resolveExifRotation(filePath: String): Pair<Float, Boolean> {
        return runCatching {
            val exif = ExifInterface(filePath)
            when (
                exif.getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            ) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f to false
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f to false
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f to false
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> 0f to true
                ExifInterface.ORIENTATION_TRANSVERSE -> 270f to true
                ExifInterface.ORIENTATION_TRANSPOSE -> 90f to true
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> 180f to true
                else -> 0f to false
            }
        }.getOrDefault(0f to false)
    }

    private fun applyExifOrientation(bitmap: Bitmap, filePath: String): Bitmap {
        val (rotationDegrees, flipHorizontal) = resolveExifRotation(filePath)
        if (rotationDegrees == 0f && !flipHorizontal) return bitmap

        val matrix = Matrix().apply {
            if (flipHorizontal) {
                postScale(-1f, 1f)
            }
            if (rotationDegrees != 0f) {
                postRotate(rotationDegrees)
            }
        }
        return runCatching {
            val rotated = Bitmap.createBitmap(
                bitmap,
                0,
                0,
                bitmap.width,
                bitmap.height,
                matrix,
                true
            )
            if (rotated != bitmap) {
                bitmap.recycle()
            }
            rotated
        }.getOrDefault(bitmap)
    }

    suspend fun loadSampledBitmap(
        filePath: String,
        reqWidth: Int = 1400,
        reqHeight: Int = 1400
    ): ImageBitmap? = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(filePath)
            if (!file.exists() || !file.canRead()) return@runCatching null

            val bounds = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

            var sampleSize = 1
            while (bounds.outWidth / sampleSize > reqWidth || bounds.outHeight / sampleSize > reqHeight) {
                sampleSize *= 2
            }

            val decodeOptions = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
            }
            val rawBitmap = BitmapFactory.decodeFile(file.absolutePath, decodeOptions)
                ?: return@runCatching null
            val orientedBitmap = applyExifOrientation(rawBitmap, file.absolutePath)
            orientedBitmap.asImageBitmap()
        }.getOrNull()
    }
}

@Composable
fun UserAvatarBadge(
    preset: AvatarPreset,
    size: Dp = AppDimens.iconEmptyState,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val drawableResId = remember(preset, context) {
        if (preset == AvatarPreset.DEFAULT_CAT_EARS) {
            0
        } else {
            context.resources.getIdentifier(preset.drawableName, "drawable", context.packageName)
        }
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)),
        contentAlignment = Alignment.Center
    ) {
        if (preset == AvatarPreset.DEFAULT_CAT_EARS) {
            CatEarsSilhouetteCanvas(
                modifier = Modifier.fillMaxSize()
            )
        } else if (drawableResId != 0) {
            Image(
                painter = painterResource(id = drawableResId),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = Icons.Default.Pets,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(size * 0.55f)
            )
        }
    }
}

@Composable
private fun CatEarsSilhouetteCanvas(modifier: Modifier = Modifier) {
    val silhouetteColor = MaterialTheme.colorScheme.primary
    val innerEarColor = MaterialTheme.colorScheme.surface

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val headRadius = w * 0.21f
        val headCenter = Offset(x = w * 0.5f, y = h * 0.44f)

        val leftEarPath = Path().apply {
            moveTo(w * 0.31f, h * 0.37f)
            lineTo(w * 0.27f, h * 0.16f)
            lineTo(w * 0.44f, h * 0.27f)
            close()
        }
        drawPath(path = leftEarPath, color = silhouetteColor)

        val rightEarPath = Path().apply {
            moveTo(w * 0.69f, h * 0.37f)
            lineTo(w * 0.73f, h * 0.16f)
            lineTo(w * 0.56f, h * 0.27f)
            close()
        }
        drawPath(path = rightEarPath, color = silhouetteColor)

        val leftInnerEar = Path().apply {
            moveTo(w * 0.33f, h * 0.34f)
            lineTo(w * 0.30f, h * 0.21f)
            lineTo(w * 0.41f, h * 0.28f)
            close()
        }
        drawPath(path = leftInnerEar, color = innerEarColor.copy(alpha = 0.65f))

        val rightInnerEar = Path().apply {
            moveTo(w * 0.67f, h * 0.34f)
            lineTo(w * 0.70f, h * 0.21f)
            lineTo(w * 0.59f, h * 0.28f)
            close()
        }
        drawPath(path = rightInnerEar, color = innerEarColor.copy(alpha = 0.65f))

        drawCircle(
            color = silhouetteColor,
            radius = headRadius,
            center = headCenter
        )

        drawArc(
            color = silhouetteColor,
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = true,
            topLeft = Offset(x = w * 0.20f, y = h * 0.66f),
            size = Size(width = w * 0.60f, height = h * 0.54f)
        )
    }
}

@Composable
fun LostItemAttachedPhotoView(
    filePath: String,
    modifier: Modifier = Modifier
) {
    var isFullScreenOpen by rememberSaveable { mutableStateOf(false) }
    val bitmapState = produceState<ImageBitmap?>(initialValue = null, key1 = filePath) {
        value = PhotoAttachmentStorage.loadSampledBitmap(filePath, reqWidth = 1600, reqHeight = 1600)
    }
    val bitmap = bitmapState.value ?: return

    if (isFullScreenOpen) {
        Dialog(
            onDismissRequest = { isFullScreenOpen = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.94f))
                    .clickable { isFullScreenOpen = false },
                contentAlignment = Alignment.Center
            ) {
                Image(
                    bitmap = bitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(AppDimens.paddingMedium)
                )

                FilledIconButton(
                    onClick = { isFullScreenOpen = false },
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)
                    ),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(AppDimens.paddingLarge)
                        .size(AppDimens.iconTouchTarget)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.action_close),
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(AppDimens.skeletonWidthLong * 1.4f)
            .clip(RoundedCornerShape(AppDimens.radiusMedium))
            .background(MaterialTheme.colorScheme.surface)
            .clickable { isFullScreenOpen = true },
        contentAlignment = Alignment.Center
    ) {
        Image(
            bitmap = bitmap,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize()
        )

        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(AppDimens.paddingSmall)
        ) {
            Icon(
                imageVector = Icons.Default.ZoomIn,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .padding(AppDimens.radiusSmall)
                    .size(AppDimens.iconSmall)
            )
        }
    }
}