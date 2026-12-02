package ai.opencode.feature.media

import androidx.annotation.DrawableRes

/**
 * The desktop Antigravity file-icon theme, extracted from the local install for the personal
 * Gravity build. The icons are Google's assets: keep them out of public distributions until the
 * licensing question is settled, or replace them with open-source equivalents.
 */
object FileTypeIcons {
    @DrawableRes
    fun drawable(name: String): Int? = when (name.substringAfterLast('.', "").lowercase()) {
        "c" -> R.drawable.file_c
        "cc", "cpp", "cppm", "cxx", "c++", "h", "hh", "hpp", "hxx" -> R.drawable.file_cplus
        "py", "pyi" -> R.drawable.file_python
        "js", "mjs", "cjs" -> R.drawable.file_js
        "ts", "mts", "cts" -> R.drawable.file_ts
        "go" -> R.drawable.file_go
        "rs" -> R.drawable.file_rust
        "java" -> R.drawable.file_java
        "kt", "kts" -> R.drawable.file_kotlin
        "json", "jsonc" -> R.drawable.file_json
        "md", "mdx", "markdown" -> R.drawable.file_markdown
        "sh", "bash", "zsh", "ps1", "psm1", "bat", "cmd" -> R.drawable.file_shell
        "html", "htm" -> R.drawable.file_html
        "css", "scss", "sass", "less" -> R.drawable.file_css
        "yaml", "yml" -> R.drawable.file_yaml
        "exe" -> R.drawable.file_exe
        "pdf" -> R.drawable.file_pdf
        "png", "jpg", "jpeg", "gif", "webp", "svg", "bmp" -> R.drawable.file_image
        "ipynb" -> R.drawable.file_notebook
        "db", "db3", "sqlite", "sqlite3", "sql" -> R.drawable.file_database
        "csv", "tsv" -> R.drawable.file_csv
        "gitignore", "gitattributes", "gitmodules" -> R.drawable.file_git
        "dockerfile", "dockerignore" -> R.drawable.file_docker
        "jsx" -> R.drawable.file_react
        "tsx" -> R.drawable.file_react_ts
        "vue" -> R.drawable.file_vue
        "svelte" -> R.drawable.file_svelte
        else -> null
    }

    @DrawableRes
    fun drawableOrDocument(name: String): Int = drawable(name) ?: R.drawable.file_document
}
