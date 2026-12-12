# Keep source locations for retraced release crash reports.
-keepattributes SourceFile,LineNumberTable

# Retrofit and Gson supply their own consumer rules. ResourceApiResponse is
# populated reflectively from unannotated JSON keys.
-keep,allowoptimization class sr.app.mylenses.utils.data.api.models.ResourceApiResponse {
    <fields>;
}

# The wave animation uses property names in ObjectAnimator.ofFloat.
-keepclassmembers class com.gelitenight.waveview.library.WaveView {
    public void setWaveShiftRatio(float);
    public void setWaterLevelRatio(float);
    public void setAmplitudeRatio(float);
}

# Optional conversion annotations referenced by Joda-Time.
-dontwarn org.joda.convert.FromString
-dontwarn org.joda.convert.ToString
