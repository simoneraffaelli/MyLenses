package sr.app.mylenses.utils.data.enums

import sr.app.mylenses.utils.data.langTypeCode

enum class ResourceType(val code: String) {
    Language(langTypeCode), Undefined("");

    companion object {
        fun decode(value: String): ResourceType {
            return entries.singleOrNull { it.code == value } ?: Undefined
        }
    }
}
