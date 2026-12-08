package com.boyamakitabim.app.conversion

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

internal data class SelectedPaintLayers(val directory: File, val detail: DrawingDetail) {
    val partition
        get() = File(directory, "partition.bin")

    val boundary
        get() = DrawingStage.BOUNDARIES.file(directory)

    val ornament
        get() = DrawingStage.ORNAMENT.file(directory, detail)
}

private fun digest(file: File): String =
    MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") {
        "%02x".format(it)
    }

internal fun bindPaintLayers(photo: File, version: PortraitVersion, detail: DrawingDetail) {
    val root = stagesDirectory(photo)
    val marker = File(root, "paint-selection")
    val chosen = SelectedPaintLayers(version.inRoot(root), detail)
    if (!chosen.partition.isFile) {
        marker.delete()
        return
    }
    val temp = File.createTempFile("selection-", ".part", root)
    try {
        temp.writeText(
            listOf(version.name, detail.name, digest(coloringPageFile(photo))).joinToString("\n")
        )
        Files.move(
            temp.toPath(),
            marker.toPath(),
            StandardCopyOption.ATOMIC_MOVE,
            StandardCopyOption.REPLACE_EXISTING,
        )
    } finally {
        temp.delete()
    }
}

internal fun selectedPaintLayers(photo: File): SelectedPaintLayers? {
    val root = stagesDirectory(photo)
    val marker = File(root, "paint-selection")
    if (!marker.isFile) return null
    val values = marker.readLines()
    if (values.size != 3 || values[2] != digest(coloringPageFile(photo))) return null
    val version = PortraitVersion.entries.firstOrNull { it.name == values[0] } ?: return null
    val detail = DrawingDetail.entries.firstOrNull { it.name == values[1] } ?: return null
    return SelectedPaintLayers(version.inRoot(root), detail).takeIf {
        it.partition.isFile && it.ornament.isFile && it.boundary.isFile
    }
}
