package com.boyamakitabim.app.conversion

import android.content.res.AssetManager
import java.io.File
import java.io.IOException
import kotlin.math.roundToInt
import org.opencv.core.*
import org.opencv.geometry.Geometry
import org.opencv.imgcodecs.Imgcodecs
import org.opencv.imgproc.Imgproc
import org.opencv.objdetect.FaceDetectorYN

internal class PhoneDrawingEngine(
    private val assets: AssetManager,
    private val colorModel: ColorModel,
    private val contour: ContourModel,
    private val faces: FaceDetectorYN,
    private val useCloseUpModel: Boolean,
) : AutoCloseable {
    private val portrait = PortraitModels(assets)

    fun drawLegacy(photo: File, directory: File, checkActive: () -> Unit) =
        NativeImages().use { images ->
            with(images) {
                val decoded = keep(Imgcodecs.imread(photo.path, Imgcodecs.IMREAD_COLOR_BGR))
                val longest = maxOf(decoded.rows(), decoded.cols())
                val source =
                    if (longest > 1024)
                        resized(
                            decoded,
                            Size(
                                (decoded.cols() * 1024.0 / longest).roundToInt().toDouble(),
                                (decoded.rows() * 1024.0 / longest).roundToInt().toDouble(),
                            ),
                            Imgproc.INTER_AREA,
                        )
                    else decoded
                if (
                    source.empty() ||
                        minOf(source.rows(), source.cols()) < 40 ||
                        maxOf(source.rows(), source.cols()) > 1024
                )
                    throw ConversionException(ConversionProblem.INVALID_IMAGE)
                val deviation = keep(MatOfDouble())
                Core.meanStdDev(source, keep(MatOfDouble()), deviation)
                if (deviation.toArray().max() < 3)
                    throw ConversionException(ConversionProblem.NO_PERSON)
                val scores = portrait.partScores(source)
                checkActive()
                val sourceMask = personMask(scores, source.size())
                val box = Geometry.boundingRect(sourceMask)
                if (minOf(box.width, box.height) < 24)
                    throw ConversionException(ConversionProblem.NO_PERSON)
                val scale = minOf(532.0 / box.width, 710.0 / box.height)
                val w = (scale * box.width).roundToInt().coerceAtLeast(2)
                val h = (scale * box.height).roundToInt().coerceAtLeast(2)
                val frame = Rect((PAGE_WIDTH - w) / 2, (PAGE_HEIGHT - h) / 2, w, h)
                val rough = emptyPage()
                resized(keep(sourceMask.submat(box)), frame.size(), Imgproc.INTER_LINEAR)
                    .copyTo(keep(rough.submat(frame)))
                if (box.y + box.height >= source.rows() - 2) roundCutEdge(rough, frame)
                val shape = emptyPage()
                fillShapes(shape, rough, 255, 90.0, 1.8)
                val feather = mat()
                Imgproc.GaussianBlur(shape, feather, Size(7.0, 7.0), 1.15)
                writeStage(directory, DrawingStage.MASK, feather)
                val fitted = keep(Mat(PAPER, CvType.CV_8UC3, WHITE))
                resized(keep(source.submat(box)), frame.size(), Imgproc.INTER_LINEAR)
                    .copyTo(keep(fitted.submat(frame)))
                val alpha = mat()
                feather.convertTo(alpha, CvType.CV_32F, 1.0 / 255)
                val white = keep(Mat(PAPER, fitted.type(), WHITE))
                val inverse = mat()
                alpha.convertTo(inverse, CvType.CV_32F, -1.0, 1.0)
                val paper = mat()
                Imgproc.blendLinear(fitted, white, alpha, inverse, paper)
                writeStage(directory, DrawingStage.SUBJECT, paper)

                val face = primaryFace(paper, shape)
                val measured = face?.let { portrait.landmarks(source, it, box, frame) }
                val labels = portrait.parts(scores, source, box, frame)
                val proportions =
                    if (face != null && measured != null) PortraitProportions(face, this) else null
                val warpedShape = proportions?.image(shape, true) ?: shape
                if (proportions != null) {
                    val classes = emptyPage().apply { put(0, 0, labels) }
                    proportions.image(classes, true).get(0, 0, labels)
                }
                val bounds = Geometry.boundingRect(warpedShape)
                val fit = minOf(1.0, 530.0 / bounds.width, 706.0 / bounds.height)
                val dx = (PAGE_WIDTH - fit * bounds.width) * .5 - fit * bounds.x
                val dy = (PAGE_HEIGHT - fit * bounds.height) * .5 - fit * bounds.y
                val affine =
                    keep(Mat(2, 3, CvType.CV_64F)).apply { put(0, 0, fit, 0.0, dx, 0.0, fit, dy) }
                fun frameCharacter(input: Mat, discrete: Boolean) =
                    mat().also {
                        Imgproc.warpAffine(
                            input,
                            it,
                            affine,
                            PAPER,
                            if (discrete) Imgproc.INTER_NEAREST else Imgproc.INTER_LINEAR,
                            Core.BORDER_CONSTANT,
                            if (discrete) Scalar.all(0.0) else WHITE,
                        )
                    }
                frameCharacter(emptyPage().apply { put(0, 0, labels) }, true).get(0, 0, labels)
                val characterShape = frameCharacter(warpedShape, true)
                val points =
                    measured?.map {
                        val p = proportions?.point(it) ?: it
                        Point(fit * p.x + dx, fit * p.y + dy)
                    }
                checkActive()
                val reference = frameCharacter(proportions?.image(paper) ?: paper, false)
                val cartoon = colorModel.render(reference, characterShape, this)
                writeStage(directory, DrawingStage.CARTOON, cartoon)
                checkActive()
                val light = contour.light(cartoon, this)
                writeStage(directory, DrawingStage.CONTOURS, light)
                val construction =
                    InkCleanup(characterShape, labels, cartoon, reference, light, points)
                if (points == null) File(directory, "no-face").createNewFile()
                construction.render(directory, checkActive)
            }
        }

    fun drawVector(
        photo: File,
        directory: File,
        version: PortraitVersion,
        checkActive: () -> Unit,
    ) =
        NativeImages().use { m ->
            with(m) {
                val source = keep(Imgcodecs.imread(photo.path, Imgcodecs.IMREAD_COLOR_BGR))
                if (
                    source.empty() ||
                        minOf(source.cols(), source.rows()) < 40 ||
                        maxOf(source.cols(), source.rows()) > 2048
                )
                    throw ConversionException(ConversionProblem.INVALID_IMAGE)
                val deviation = keep(MatOfDouble())
                Core.meanStdDev(source, keep(MatOfDouble()), deviation)
                if (deviation.toArray().max() < 3)
                    throw ConversionException(ConversionProblem.NO_PERSON)
                val scores = portrait.partScores(source)
                val primary = personMask(scores, source.size())
                val box = Geometry.boundingRect(primary)
                if (minOf(box.width, box.height) < 24)
                    throw ConversionException(ConversionProblem.NO_PERSON)
                checkActive()
                val placement = PortraitLayout(source, primary, scores, box, this)
                val probe = resized(placement.reference, PAPER, Imgproc.INTER_AREA)
                val probeShape = resized(placement.silhouette, PAPER, Imgproc.INTER_NEAREST)
                val face = primaryFace(probe, probeShape)
                fun measured(candidate: FloatArray?) =
                    candidate?.let { portrait.landmarks(source, it, box, placement.probeFrame) }
                val detected = measured(face)
                val fallback =
                    if (detected == null)
                        measured(placement.faceProposal())
                    else null
                val landmarks = (detected ?: fallback)?.map { Point(it.x * 2, it.y * 2) }
                val page = placement.frame(landmarks, version == PortraitVersion.CHARACTER)
                if (page.points == null) File(directory, "no-face").createNewFile()
                checkActive()
                val small = resized(page.reference, PAPER, Imgproc.INTER_AREA)
                val smallShape = resized(page.silhouette, PAPER, Imgproc.INTER_NEAREST)
                val cartoon = colorModel.render(small, smallShape, this)
                writeStage(directory, DrawingStage.CARTOON, cartoon)
                val learned = contour.light(cartoon, this)
                writeStage(directory, DrawingStage.CONTOURS, learned)
                checkActive()
                val facePrior =
                    if (useCloseUpModel)
                        CloseUpFace.predict(page, colorModel, contour, this)
                    else null
                if (version != PortraitVersion.PREVIOUS)
                    writeStage(
                        directory,
                        DrawingStage.FACE_PRIOR,
                        facePrior ?: keep(Mat(ART, CvType.CV_8U, WHITE)),
                    )
                VectorColoringPage(
                        page,
                        learned,
                        facePrior,
                        directory,
                        true,
                        version != PortraitVersion.PREVIOUS,
                        checkActive,
                    )
                    .render()
            }
        }

    private fun NativeImages.personMask(scores: FloatArray, original: Size): Mat {
        // The model has six logits per pixel. Treat all five foreground classes as person.
        val bytes = ByteArray(256 * 256)
        for (i in bytes.indices) {
            val off = 6 * i
            var best = scores[off + 1]
            for (c in 2..5) best = maxOf(best, scores[off + c])
            bytes[i] = if (best > scores[off]) -1 else 0
        }
        val small = keep(Mat(256, 256, CvType.CV_8UC1)).apply { put(0, 0, bytes) }
        Imgproc.morphologyEx(small, small, Imgproc.MORPH_CLOSE, kernel(3))
        val map = mat()
        val stats = mat()
        val count = Imgproc.connectedComponentsWithStats(small, map, stats, mat())
        val biggest =
            (1 until count).maxByOrNull { stats.get(it, Imgproc.CC_STAT_AREA)[0] }
                ?: throw ConversionException(ConversionProblem.NO_PERSON)
        val mainArea = stats.get(biggest, Imgproc.CC_STAT_AREA)[0]
        if (mainArea < small.total() * .018) throw ConversionException(ConversionProblem.NO_PERSON)
        val selected = equalsLabel(map, biggest)
        val near = mat()
        Imgproc.dilate(selected, near, kernel(33))
        for (id in 1 until count) {
            if (id == biggest || stats.get(id, Imgproc.CC_STAT_AREA)[0] !in 38.0..(mainArea * .2))
                continue
            val fragment = equalsLabel(map, id)
            val overlap = mat()
            Core.bitwise_and(near, fragment, overlap)
            if (Core.countNonZero(overlap) > 0) Core.bitwise_or(selected, fragment, selected)
        }
        val full = resized(selected, original, Imgproc.INTER_LINEAR)
        Imgproc.threshold(full, full, 127.0, 255.0, Imgproc.THRESH_BINARY)
        return full
    }

    private fun roundCutEdge(mask: Mat, frame: Rect) {
        val bottom = frame.y + frame.height - 1
        val row = mask.row(bottom - 1)
        val cut =
            try {
                Geometry.boundingRect(row)
            } finally {
                row.release()
            }
        if (cut.width < frame.width * .23) return
        val cx = cut.x + cut.width * .5
        val depth = minOf(frame.height * .09, cut.width * .16)
        val data = ByteArray(mask.total().toInt())
        mask.get(0, 0, data)
        for (x in frame.x until frame.x + frame.width) {
            val t = ((x - cx) / (cut.width * .5)).coerceIn(-1.0, 1.0)
            val stop = (bottom - depth * t * t).roundToInt()
            for (y in stop + 1..bottom) data[y * PAGE_WIDTH + x] = 0
        }
        mask.put(0, 0, data)
    }

    private fun NativeImages.primaryFace(paper: Mat, mask: Mat): FloatArray? {
        fun detect(image: Mat, scale: Float): FloatArray? {
            val rows = mat()
            faces.setInputSize(image.size())
            faces.detect(image, rows)
            return (0 until rows.rows())
                .map {
                    FloatArray(rows.cols()).also { f ->
                        rows.get(it, 0, f)
                        for (k in 0..13) f[k] /= scale
                    }
                }
                .filter {
                    mask
                        .get(
                            (it[1] + it[3] / 2).toInt().coerceIn(0, PAGE_HEIGHT - 1),
                            (it[0] + it[2] / 2).toInt().coerceIn(0, PAGE_WIDTH - 1),
                        )[0] > 0
                }
                .maxByOrNull { it[2] * it[3] * it[14] }
        }
        return detect(paper, 1f)
            ?: detect(
                resized(
                    keep(paper.rowRange(0, PAGE_HEIGHT * 2 / 3)),
                    Size(PAGE_WIDTH * 1.5, (PAGE_HEIGHT * 2 / 3) * 1.5),
                    Imgproc.INTER_LINEAR,
                ),
                1.5f,
            )
    }

    override fun close() {
        try {
            colorModel.close()
        } finally {
            contour.close()
        }
    }
}

internal fun writeStage(
    directory: File,
    stage: DrawingStage,
    image: Mat,
    detail: DrawingDetail = DrawingDetail.MEDIUM,
) {
    val parameters = MatOfInt(Imgcodecs.IMWRITE_PNG_COMPRESSION, 1)
    try {
        if (!Imgcodecs.imwrite(stage.file(directory, detail).path, image, parameters))
            throw IOException("PNG")
    } finally {
        parameters.release()
    }
}
