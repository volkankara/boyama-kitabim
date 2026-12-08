package com.boyamakitabim.app.conversion

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.annotation.StringRes
import com.boyamakitabim.app.R
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal enum class DrawingDetail(@param:StringRes val label: Int) {
    LOW(R.string.detail_low),
    MEDIUM(R.string.detail_medium),
    HIGH(R.string.detail_high);

    fun page(directory: File) = File(directory, "page-${name.lowercase()}.png")
}

internal enum class DrawingStage(
    val stem: String,
    @param:StringRes val label: Int,
    val perDetail: Boolean = false,
) {
    MASK("mask", R.string.stage_mask),
    SUBJECT("subject", R.string.stage_subject),
    CLASSES("classes", R.string.stage_classes),
    FRAME("frame", R.string.stage_frame),
    CARTOON("cartoon", R.string.stage_cartoon),
    CONTOURS("contours", R.string.stage_contours),
    HAIR("hair", R.string.stage_hair),
    BEARD("beard", R.string.stage_beard),
    HANDS("hands", R.string.stage_hands),
    CLOTHES("clothes", R.string.stage_clothes),
    WIDTHS("widths", R.string.stage_widths),
    BINARY("binary", R.string.stage_binary, true),
    CLEAN("clean", R.string.stage_clean, true),
    FACE("face", R.string.stage_face, true),
    FACE_PRIOR("face-prior", R.string.stage_face_prior),
    EXPRESSION_GUIDE("expression-guide", R.string.stage_expression_guide),
    BOUNDARIES("boundaries", R.string.stage_boundaries),
    ORNAMENT("ornament", R.string.stage_ornament, true),
    FEATURE_REGIONS("feature-regions", R.string.stage_feature_regions),
    PAGE("page", R.string.stage_page, true);

    fun file(directory: File, detail: DrawingDetail = DrawingDetail.MEDIUM) =
        File(directory, (if (perDetail) "$stem-${detail.name.lowercase()}" else stem) + ".png")
}

internal fun stagesDirectory(photo: File) =
    File(photo.parentFile, "${photo.nameWithoutExtension}.stages")

internal enum class PortraitVersion(val subdirectory: String) {
    NATURAL(""),
    CHARACTER("character"),
    PREVIOUS("previous-1710");

    fun inRoot(root: File) = if (this == NATURAL) root else File(root, subdirectory)
}

internal interface ComparableCartoonConverter : StagedCartoonConverter {
    suspend fun prepareVersion(photo: File, directory: File, version: PortraitVersion)

    override suspend fun prepare(photo: File, directory: File) =
        prepareVersion(photo, directory, PortraitVersion.NATURAL)
}

internal interface StagedCartoonConverter : CartoonConverter {
    /** The caller owns the private, initially empty directory, including cancellation cleanup. */
    suspend fun prepare(photo: File, directory: File)

    override suspend fun convert(photo: File): Bitmap {
        val work =
            withContext(Dispatchers.IO) {
                Files.createTempDirectory(photo.parentFile!!.toPath(), "drawing-").toFile()
            }
        try {
            prepare(photo, work)
            return decodeOwnedBitmap(Dispatchers.IO) {
                BitmapFactory.decodeFile(DrawingDetail.MEDIUM.page(work).path)
                    ?: throw ConversionException(ConversionProblem.INVALID_IMAGE)
            }
        } finally {
            work.deleteRecursively()
        }
    }
}
