package sr.app.mylenses.utils.data.api.models

import com.google.errorprone.annotations.Keep
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.joda.time.DateTime
import sr.app.mylenses.utils.data.defaultApiBaseUrl
import sr.app.mylenses.utils.data.enums.ResourceType
import sr.app.mylenses.utils.data.langTypeCode
import sr.app.mylenses.utils.data.mapper.Mapper
import sr.app.mylenses.utils.data.model.Resource
import sr.app.mylenses.utils.lang.isLanguageFile

@Keep
data class ResourceApiResponse(
    val fileName: String?,
    val url: String?,
    val type: String?,
    val lastUpdated: DateTime?
) : Mapper<Resource> {
    override fun map(): Resource {
        require(type == langTypeCode && fileName != null && isLanguageFile(fileName))
        require(!url.isNullOrBlank() && defaultApiBaseUrl.toHttpUrl().resolve(url) != null)
        return Resource(fileName, url, ResourceType.Language, requireNotNull(lastUpdated))
    }
}
