# Keep source locations for retraced release crash reports.
-keepattributes SourceFile,LineNumberTable

# Retrofit and Gson supply their own consumer rules. ResourceApiResponse is
# populated reflectively from unannotated JSON keys.
-keep,allowoptimization class sr.app.mylenses.utils.data.api.models.ResourceApiResponse {
    <fields>;
}

# Optional conversion annotations referenced by Joda-Time.
-dontwarn org.joda.convert.FromString
-dontwarn org.joda.convert.ToString
