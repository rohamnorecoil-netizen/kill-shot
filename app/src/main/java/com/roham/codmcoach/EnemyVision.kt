package com.roham.codmcoach

import android.content.Context
import android.graphics.Bitmap
import android.graphics.RectF
import org.tensorflow.lite.task.vision.detector.ObjectDetector
import org.tensorflow.lite.support.image.TensorImage

data class PersonHit(val box: RectF, val confidence: Float)

class EnemyVision(context: Context) : AutoCloseable {
    private val detector: ObjectDetector

    init {
        val options = ObjectDetector.ObjectDetectorOptions.builder()
            .setScoreThreshold(0.10f)
            .setMaxResults(15)
            .build()
        detector = ObjectDetector.createFromFileAndOptions(
            context, "efficientdet_lite0.tflite", options
        )
    }

    fun detect(bitmap: Bitmap): List<PersonHit> {
        val input = TensorImage.fromBitmap(bitmap)
        return detector.detect(input).mapNotNull { item ->
            val person = item.categories.firstOrNull {
                it.label.equals("person", ignoreCase = true)
            } ?: return@mapNotNull null
            PersonHit(RectF(item.boundingBox), person.score)
        }
    }

    override fun close() {
        detector.close()
    }
}
