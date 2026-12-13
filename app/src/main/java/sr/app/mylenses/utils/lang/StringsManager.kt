package sr.app.mylenses.utils.lang

import sr.app.mylenses.MyLensesApp

object StringsManager {
    internal val files by lazy { LanguageFiles(MyLensesApp.instance) }

    // Keep a consistent set of labels until the next process start.
    val publicMap = files.load(langFileName(currentLocale.language))

    fun init() {}

    fun get(key: String, vararg args: Any): String {
        val text = publicMap[key] ?: return key
        return if (args.isEmpty()) text else String.format(text, *args)
    }
}
