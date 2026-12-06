package com.hkmtech.luminaaicam.ai

import android.content.Context
import com.hkmtech.luminaaicam.model.ColorTuneSettings
import com.hkmtech.luminaaicam.model.DEFAULT_TONE_CURVE_POINTS
import com.hkmtech.luminaaicam.model.FilterPreset
import com.hkmtech.luminaaicam.model.HslColorBand
import com.hkmtech.luminaaicam.model.RelightMode
import com.hkmtech.luminaaicam.model.SavedLookRecipe
import com.hkmtech.luminaaicam.model.SelectiveMaskType
import org.json.JSONArray
import org.json.JSONObject

/**
 * Local JSON persistence for user-created Look Recipes (filter preset + color grading + bokeh).
 */
class LookRecipeStore(context: Context) {

    private val prefs = context.getSharedPreferences("hkmtech_look_recipes", Context.MODE_PRIVATE)

    fun loadAll(): List<SavedLookRecipe> {
        val raw = prefs.getString(KEY_RECIPES, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val presetName = o.optString("filter", FilterPreset.NONE.name)
                    val preset = FilterPreset.entries.firstOrNull { it.name == presetName } ?: FilterPreset.NONE
                    val t = o.optJSONObject("tune")
                    val tune = if (t != null) {
                        ColorTuneSettings(
                            exposure = t.optDouble("exposure", 0.0).toFloat(),
                            brightness = t.optDouble("brightness", 0.0).toFloat(),
                            lightness = t.optDouble("lightness", 0.0).toFloat(),
                            lightRange = t.optDouble("lightRange", 0.0).toFloat(),
                            darkRange = t.optDouble("darkRange", 0.0).toFloat(),
                            contrast = t.optDouble("contrast", 0.0).toFloat(),
                            highlights = t.optDouble("highlights", 0.0).toFloat(),
                            shadows = t.optDouble("shadows", 0.0).toFloat(),
                            curveShadows = t.optDouble("curveShadows", 0.0).toFloat(),
                            curveMidtones = t.optDouble("curveMidtones", 0.0).toFloat(),
                            curveHighlights = t.optDouble("curveHighlights", 0.0).toFloat(),
                            whiteCurvePoints = parseCurveArray(t.optJSONArray("whiteCurve")),
                            redCurvePoints = parseCurveArray(t.optJSONArray("redCurve")),
                            greenCurvePoints = parseCurveArray(t.optJSONArray("greenCurve")),
                            blueCurvePoints = parseCurveArray(t.optJSONArray("blueCurve")),
                            warmth = t.optDouble("warmth", 0.0).toFloat(),
                            tint = t.optDouble("tint", 0.0).toFloat(),
                            vibrance = t.optDouble("vibrance", 0.0).toFloat(),
                            saturation = t.optDouble("saturation", 1.0).toFloat(),
                            hslHueShifts = parseHslArray(t.optJSONArray("hslHue")),
                            hslSatShifts = parseHslArray(t.optJSONArray("hslSat")),
                            hslLumShifts = parseHslArray(t.optJSONArray("hslLum")),
                            posterize = t.optDouble("posterize", 0.0).toFloat(),
                            fade = t.optDouble("fade", 0.0).toFloat(),
                            sharpness = t.optDouble("sharpness", 0.0).toFloat(),
                            clarity = t.optDouble("clarity", 0.0).toFloat(),
                            denoise = t.optDouble("denoise", 0.0).toFloat(),
                            vignette = t.optDouble("vignette", 0.0).toFloat(),
                            filmGrain = t.optDouble("filmGrain", 0.0).toFloat(),
                            dispersionIntensity = t.optDouble("dispersionIntensity", 0.0).toFloat(),
                            dispersionHue = t.optDouble("dispersionHue", 0.0).toFloat(),
                            dispersionSize = t.optDouble("dispersionSize", 0.35).toFloat(),
                            halation = t.optDouble("halation", 0.0).toFloat(),
                            bloom = t.optDouble("bloom", 0.0).toFloat(),
                            glitchAmount = t.optDouble("glitchAmount", 0.0).toFloat(),
                            splitShadowHue = t.optDouble("splitShadowHue", 200.0).toFloat(),
                            splitShadowSat = t.optDouble("splitShadowSat", 0.0).toFloat(),
                            splitMidHue = t.optDouble("splitMidHue", 45.0).toFloat(),
                            splitMidSat = t.optDouble("splitMidSat", 0.0).toFloat(),
                            splitHighHue = t.optDouble("splitHighHue", 38.0).toFloat(),
                            splitHighSat = t.optDouble("splitHighSat", 0.0).toFloat(),
                            splitBalance = t.optDouble("splitBalance", 0.0).toFloat(),
                            maskType = SelectiveMaskType.entries.firstOrNull {
                                it.name == t.optString("maskType", SelectiveMaskType.OFF.name)
                            } ?: SelectiveMaskType.OFF,
                            maskCenterX = t.optDouble("maskCenterX", 0.5).toFloat(),
                            maskCenterY = t.optDouble("maskCenterY", 0.5).toFloat(),
                            maskRadiusX = t.optDouble("maskRadiusX", 0.38).toFloat(),
                            maskRadiusY = t.optDouble("maskRadiusY", 0.34).toFloat(),
                            maskAngleDeg = t.optDouble("maskAngleDeg", 0.0).toFloat(),
                            maskFeather = t.optDouble("maskFeather", 0.45).toFloat(),
                            maskInvert = t.optBoolean("maskInvert", false),
                            maskExposure = t.optDouble("maskExposure", 0.0).toFloat(),
                            maskClarity = t.optDouble("maskClarity", 0.0).toFloat(),
                            maskVibrance = t.optDouble("maskVibrance", 0.0).toFloat(),
                            maskWarmth = t.optDouble("maskWarmth", 0.0).toFloat(),
                            maskBlur = t.optDouble("maskBlur", 0.0).toFloat(),
                            skinRetouch = t.optDouble("skinRetouch", 0.0).toFloat(),
                            eyeTeethBrighten = t.optDouble("eyeTeethBrighten", 0.0).toFloat(),
                            wideDewarp = t.optDouble("wideDewarp", 0.0).toFloat(),
                            wideFalloffFix = t.optDouble("wideFalloffFix", 0.0).toFloat(),
                            relightMode = RelightMode.entries.firstOrNull {
                                it.name == t.optString("relightMode", RelightMode.OFF.name)
                            } ?: RelightMode.OFF,
                            relightX = t.optDouble("relightX", 0.25).toFloat(),
                            relightY = t.optDouble("relightY", 0.22).toFloat(),
                            relightStrength = t.optDouble("relightStrength", 0.65).toFloat()
                        )
                    } else ColorTuneSettings()
                    add(
                        SavedLookRecipe(
                            id = o.optString("id", "look_$i"),
                            name = o.optString("name", "Look ${i + 1}"),
                            filterPreset = preset,
                            autoEnhance = o.optBoolean("autoEnhance", false),
                            tune = tune,
                            bokehStrength = o.optDouble("bokeh", 0.6).toFloat()
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveRecipe(recipe: SavedLookRecipe): List<SavedLookRecipe> {
        val updated = (listOf(recipe) + loadAll().filterNot { it.id == recipe.id }).take(20)
        persist(updated)
        return updated
    }

    fun deleteRecipe(id: String): List<SavedLookRecipe> {
        val updated = loadAll().filterNot { it.id == id }
        persist(updated)
        return updated
    }

    private fun persist(list: List<SavedLookRecipe>) {
        val arr = JSONArray()
        list.forEach { r ->
            val t = JSONObject().apply {
                put("exposure", r.tune.exposure)
                put("brightness", r.tune.brightness)
                put("lightness", r.tune.lightness)
                put("lightRange", r.tune.lightRange)
                put("darkRange", r.tune.darkRange)
                put("contrast", r.tune.contrast)
                put("highlights", r.tune.highlights)
                put("shadows", r.tune.shadows)
                put("curveShadows", r.tune.curveShadows)
                put("curveMidtones", r.tune.curveMidtones)
                put("curveHighlights", r.tune.curveHighlights)
                put("whiteCurve", toJsonArray(r.tune.whiteCurvePoints))
                put("redCurve", toJsonArray(r.tune.redCurvePoints))
                put("greenCurve", toJsonArray(r.tune.greenCurvePoints))
                put("blueCurve", toJsonArray(r.tune.blueCurvePoints))
                put("warmth", r.tune.warmth)
                put("tint", r.tune.tint)
                put("vibrance", r.tune.vibrance)
                put("saturation", r.tune.saturation)
                put("hslHue", toJsonArray(r.tune.hslHueShifts))
                put("hslSat", toJsonArray(r.tune.hslSatShifts))
                put("hslLum", toJsonArray(r.tune.hslLumShifts))
                put("posterize", r.tune.posterize)
                put("fade", r.tune.fade)
                put("sharpness", r.tune.sharpness)
                put("clarity", r.tune.clarity)
                put("denoise", r.tune.denoise)
                put("vignette", r.tune.vignette)
                put("filmGrain", r.tune.filmGrain)
                put("dispersionIntensity", r.tune.dispersionIntensity)
                put("dispersionHue", r.tune.dispersionHue)
                put("dispersionSize", r.tune.dispersionSize)
                put("halation", r.tune.halation)
                put("bloom", r.tune.bloom)
                put("glitchAmount", r.tune.glitchAmount)
                put("splitShadowHue", r.tune.splitShadowHue)
                put("splitShadowSat", r.tune.splitShadowSat)
                put("splitMidHue", r.tune.splitMidHue)
                put("splitMidSat", r.tune.splitMidSat)
                put("splitHighHue", r.tune.splitHighHue)
                put("splitHighSat", r.tune.splitHighSat)
                put("splitBalance", r.tune.splitBalance)
                put("maskType", r.tune.maskType.name)
                put("maskCenterX", r.tune.maskCenterX)
                put("maskCenterY", r.tune.maskCenterY)
                put("maskRadiusX", r.tune.maskRadiusX)
                put("maskRadiusY", r.tune.maskRadiusY)
                put("maskAngleDeg", r.tune.maskAngleDeg)
                put("maskFeather", r.tune.maskFeather)
                put("maskInvert", r.tune.maskInvert)
                put("maskExposure", r.tune.maskExposure)
                put("maskClarity", r.tune.maskClarity)
                put("maskVibrance", r.tune.maskVibrance)
                put("maskWarmth", r.tune.maskWarmth)
                put("maskBlur", r.tune.maskBlur)
                put("skinRetouch", r.tune.skinRetouch)
                put("eyeTeethBrighten", r.tune.eyeTeethBrighten)
                put("wideDewarp", r.tune.wideDewarp)
                put("wideFalloffFix", r.tune.wideFalloffFix)
                put("relightMode", r.tune.relightMode.name)
                put("relightX", r.tune.relightX)
                put("relightY", r.tune.relightY)
                put("relightStrength", r.tune.relightStrength)
            }
            arr.put(
                JSONObject().apply {
                    put("id", r.id)
                    put("name", r.name)
                    put("filter", r.filterPreset.name)
                    put("autoEnhance", r.autoEnhance)
                    put("tune", t)
                    put("bokeh", r.bokehStrength)
                }
            )
        }
        prefs.edit().putString(KEY_RECIPES, arr.toString()).apply()
    }

    private fun parseHslArray(arr: JSONArray?): List<Float> {
        val count = HslColorBand.entries.size
        if (arr == null || arr.length() != count) return List(count) { 0f }
        return List(count) { idx -> arr.optDouble(idx, 0.0).toFloat() }
    }

    private fun parseCurveArray(arr: JSONArray?): List<Float> {
        val count = DEFAULT_TONE_CURVE_POINTS.size
        if (arr == null || arr.length() != count) return DEFAULT_TONE_CURVE_POINTS
        return List(count) { idx -> arr.optDouble(idx, DEFAULT_TONE_CURVE_POINTS[idx].toDouble()).toFloat() }
    }

    private fun toJsonArray(values: List<Float>): JSONArray = JSONArray().apply {
        values.forEach { put(it.toDouble()) }
    }

    companion object {
        private const val KEY_RECIPES = "recipes_json"
    }
}
