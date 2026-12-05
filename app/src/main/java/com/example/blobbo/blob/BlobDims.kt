package com.example.blobbo.blob

/** Overlay window size and body geometry, shared by the service and the renderer. */
class BlobDims(val d: Float) {
    val win = 140f * d
    val cx = win / 2f
    val cy = win * 0.43f
    val r = 40f * d
    val ry = r * 0.94f
}
