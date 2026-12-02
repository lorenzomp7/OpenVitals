package tech.mmarca.openvitals.domain.insights

import java.time.LocalDate
import tech.mmarca.openvitals.domain.preferences.BiologicalSex
import tech.mmarca.openvitals.domain.preferences.BodyProfile

/** Lean mass, bone mass and body water estimated where no device measured them. */
data class BodyCompositionEstimate(val leanMassKg: Double, val boneMassKg: Double, val bodyWaterKg: Double)

/**
 * The body's lean mass, bone and water from what is known of it. With a body fat reading
 * (a DEXA scan, a scale) lean mass is the weight less the fat; without one it comes from
 * height, weight and sex (Boer, 1984). Water is 73% of the lean mass when the fat is known,
 * else from height, weight, age and sex (Watson, 1980). Bone is taken as 5% of lean mass.
 * Null when the inputs for either path are missing.
 */
fun estimateBodyComposition(
    weightKg: Double?,
    bodyFatPercent: Double?,
    profile: BodyProfile,
    today: LocalDate = LocalDate.now(),
): BodyCompositionEstimate? {
    val weight = (weightKg ?: profile.weightKg)?.takeIf { it > 0.0 } ?: return null
    val fat = bodyFatPercent?.takeIf { it in MinFatPercent..MaxFatPercent }
    if (fat != null) {
        val lean = weight * (1.0 - fat / 100.0)
        return BodyCompositionEstimate(lean, lean * BoneShareOfLean, lean * WaterShareOfLean)
    }
    val sex = profile.sex ?: return null
    val height = profile.heightCm?.takeIf { it > 0.0 } ?: return null
    val lean = when (sex) {
        BiologicalSex.MALE -> 0.407 * weight + 0.267 * height - 19.2
        BiologicalSex.FEMALE -> 0.252 * weight + 0.473 * height - 48.3
    }.takeIf { it > 0.0 && it < weight } ?: return null
    val water = when (sex) {
        BiologicalSex.MALE -> {
            val age = profile.ageYears(today) ?: return null
            2.447 - 0.09516 * age + 0.1074 * height + 0.3362 * weight
        }
        BiologicalSex.FEMALE -> -2.097 + 0.1069 * height + 0.2466 * weight
    }
    return BodyCompositionEstimate(lean, lean * BoneShareOfLean, water)
}

private const val MinFatPercent = 2.0
private const val MaxFatPercent = 70.0
private const val BoneShareOfLean = 0.05
private const val WaterShareOfLean = 0.73
