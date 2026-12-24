package io.github.valeng.loopivy.media

/** In pixels. The large one is for a whole screen and takes 2 MB of memory, so never keep more than one. */
enum class PictureSize(val width: Int, val height: Int) {
    SMALL(width = 320, height = 180),
    LARGE(width = 960, height = 540),
}
