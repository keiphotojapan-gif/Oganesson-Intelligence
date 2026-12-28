package dev.oganesson.intelligence

/** The same animated geometry drives both the hardware fallback and Backdrop.
 * Physical pixels in the assistant view's local coordinate system. */
data class GlassMotionFrame(
    val left:Float,val top:Float,val width:Float,val height:Float,
    val visibility:Float,val morph:Float,val audio:Float,val phase:Float,
    val glass:Float,val strength:Float,val spread:Float
)
