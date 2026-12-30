package com.termux.app

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.FileProvider
import com.termux.BuildConfig
import com.termux.R
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Built-in monochrome Workspace File Browser for ~/, AntigravityInbox, and Downloads.
 * Works reliably on all OEMs (MIUI/HyperOS/OxygenOS) where system DocumentsProvider pickers fail,
 * with inline code/text/image preview, Send-to-Chat, Share, Delete, and Open-in-Terminal.
 */
object WorkspaceFileBrowserDialog {

    private val IMAGE_EXTS = setOf("png", "jpg", "jpeg", "webp", "gif", "bmp", "svg")
    private val ARCHIVE_EXTS = setOf("zip", "tar", "gz", "tgz", "zst", "xz", "bz2", "7z", "rar", "apk", "jar")
    private val CODE_EXTS = setOf(
        "json", "jsonl", "kt", "java", "py", "js", "ts", "tsx", "jsx",
        "c", "cpp", "h", "hpp", "rs", "go", "sh", "bash", "zsh", "yml", "yaml", "toml", "xml",
        "html", "htm", "css", "scss", "sql", "gradle", "properties", "env", "conf", "ini"
    )
    private val TEXT_EXTS = CODE_EXTS + setOf("txt", "md", "markdown", "log", "csv", "tsv")

    interface Callbacks {
        fun onOpenInTerminal(dir: File)
        fun onInsertToChat(text: String)
        fun onCopyText(label: String, text: String)
        fun onOpenSystemFilesApp()
    }

    fun show(context: Context, callbacks: Callbacks, initialDir: File = File(AntigravityEngine.HOME_DIR)): AlertDialog {
        val agy = AgyPalette.resolve(context)
        val dp = context.resources.displayMetrics.density
        lateinit var dlg: AlertDialog

        var currentDir = if (initialDir.isDirectory) initialDir else File(AntigravityEngine.HOME_DIR)
        var showHidden = false
        var filterQuery = ""

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = context.resources.configuration.layoutDirection
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 18f * dp
                setColor(agy.card)
                setStroke((1f * dp).roundToInt().coerceAtLeast(1), agy.cardBorder)
            }
            setPadding((14 * dp).toInt(), (12 * dp).toInt(), (14 * dp).toInt(), (12 * dp).toInt())
        }

        // Header
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding((2 * dp).toInt(), 0, 0, (8 * dp).toInt())
            addView(TextView(context).apply {
                text = context.getString(R.string.agy_files_browser_title)
                textSize = 15.5f
                setTypeface(Typeface.DEFAULT, Typeface.BOLD)
                setTextColor(agy.foreground)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            addView(TextView(context).apply {
                text = context.getString(R.string.agy_files_btn_system)
                textSize = 11.5f
                setTextColor(agy.secondaryForeground)
                background = agy.secondaryButtonDrawable(dp, 9f)
                setPadding((9 * dp).toInt(), (5 * dp).toInt(), (9 * dp).toInt(), (5 * dp).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = (6 * dp).toInt() }
                setOnClickListener {
                    dlg.dismiss()
                    callbacks.onOpenSystemFilesApp()
                }
            })
            addView(ImageButton(context).apply {
                setImageResource(R.drawable.ic_agy_close)
                imageTintList = ColorStateList.valueOf(agy.secondaryForeground)
                background = agy.dockTileRippleDrawable(dp)
                contentDescription = context.getString(R.string.agy_btn_close)
                val p = (6 * dp).toInt()
                setPadding(p, p, p, p)
                layoutParams = LinearLayout.LayoutParams((30 * dp).toInt(), (30 * dp).toInt())
                setOnClickListener { dlg.dismiss() }
            })
        }
        root.addView(header)

        // Quick root shortcuts: Home | Inbox | Downloads | Hidden toggle
        val rootsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (8 * dp).toInt() }
        }
        val listContainer = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val txtPath = TextView(context).apply {
            textSize = 11.5f
            typeface = Typeface.MONOSPACE
            setTextColor(agy.secondaryForeground)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.START
            textDirection = View.TEXT_DIRECTION_LTR
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        lateinit var renderDir: () -> Unit

        fun makeChip(label: String, onClick: (TextView) -> Unit): TextView = TextView(context).apply {
            text = label
            textSize = 11.5f
            textDirection = View.TEXT_DIRECTION_LTR
            setTextColor(agy.foreground)
            gravity = Gravity.CENTER
            background = agy.secondaryButtonDrawable(dp, 9f)
            setPadding((9 * dp).toInt(), (6 * dp).toInt(), (9 * dp).toInt(), (6 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = (5 * dp).toInt()
            }
            setOnClickListener {
                ControlCenterMotion.performTickHaptic(it)
                onClick(this)
            }
        }

        rootsRow.addView(makeChip("~ Home") {
            currentDir = File(AntigravityEngine.HOME_DIR)
            renderDir()
        })
        rootsRow.addView(makeChip("Inbox") {
            currentDir = AntigravityFileHelper.getShareInboxDir()
            renderDir()
        })
        rootsRow.addView(makeChip("Downloads") {
            currentDir = AntigravityFileHelper.getDownloadsDir()
            renderDir()
        })
        val btnHidden = makeChip(".*") { tv ->
            showHidden = !showHidden
            tv.background = if (showHidden) agy.primaryButtonDrawable(dp, 9f) else agy.secondaryButtonDrawable(dp, 9f)
            tv.setTextColor(if (showHidden) agy.primaryForeground else agy.foreground)
            renderDir()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        rootsRow.addView(btnHidden)
        root.addView(rootsRow)

        // Path + Up + Open in Terminal bar
        val pathBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = agy.insetPaneDrawable(dp)
            setPadding((10 * dp).toInt(), (6 * dp).toInt(), (8 * dp).toInt(), (6 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (8 * dp).toInt() }
        }
        val btnUp = ImageButton(context).apply {
            setImageResource(R.drawable.ic_agy_arrow_up)
            imageTintList = ColorStateList.valueOf(agy.foreground)
            background = agy.dockTileRippleDrawable(dp)
            contentDescription = "Up"
            val p = (6 * dp).toInt()
            setPadding(p, p, p, p)
            layoutParams = LinearLayout.LayoutParams((30 * dp).toInt(), (30 * dp).toInt()).apply {
                marginEnd = (4 * dp).toInt()
            }
            setOnClickListener {
                ControlCenterMotion.performTickHaptic(it)
                currentDir.parentFile?.takeIf { it.canRead() }?.let { parent ->
                    currentDir = parent
                    renderDir()
                }
            }
        }
        val btnTermHere = ImageButton(context).apply {
            setImageResource(R.drawable.ic_agy_terminal)
            imageTintList = ColorStateList.valueOf(agy.primaryForeground)
            background = agy.primaryButtonDrawable(dp, 8f)
            contentDescription = "Open in Terminal"
            val p = (6 * dp).toInt()
            setPadding(p, p, p, p)
            layoutParams = LinearLayout.LayoutParams((32 * dp).toInt(), (28 * dp).toInt()).apply {
                marginStart = (6 * dp).toInt()
            }
            setOnClickListener {
                ControlCenterMotion.performTickHaptic(it)
                dlg.dismiss()
                callbacks.onOpenInTerminal(currentDir)
            }
        }
        pathBar.addView(btnUp)
        pathBar.addView(txtPath)
        pathBar.addView(btnTermHere)
        root.addView(pathBar)

        // Filter input
        val searchInput = EditText(context).apply {
            hint = context.getString(R.string.agy_files_search_hint)
            setSingleLine(true)
            textSize = 12.5f
            setTextColor(agy.foreground)
            setHintTextColor(agy.mutedForeground)
            background = agy.fastPickDrawable(dp, focused = false)
            setPadding((12 * dp).toInt(), (8 * dp).toInt(), (12 * dp).toInt(), (8 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (8 * dp).toInt() }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: Editable?) {
                    filterQuery = s?.toString()?.trim().orEmpty()
                    renderDir()
                }
            })
        }
        root.addView(searchInput)

        fun showFileActions(file: File) {
            val actions = arrayOf(
                context.getString(R.string.agy_files_action_preview),
                context.getString(R.string.agy_files_action_send_chat),
                context.getString(R.string.agy_files_action_copy_path),
                context.getString(R.string.agy_files_action_share),
                context.getString(R.string.agy_btn_remove)
            )
            AntigravityDialogHelper.showChoiceDialog(context, file.name, actions) { which ->
                when (which) {
                    0 -> showFilePreview(context, file, callbacks)
                    1 -> {
                        val ext = file.extension.lowercase(Locale.US)
                        val payload = if (ext in TEXT_EXTS && file.length() <= 64 * 1024L) {
                            val content = runCatching { file.readText(Charsets.UTF_8) }.getOrNull()
                            if (!content.isNullOrBlank()) {
                                "File: `${file.absolutePath}`\n```$ext\n${content.take(8000)}\n```"
                            } else file.absolutePath
                        } else {
                            file.absolutePath
                        }
                        dlg.dismiss()
                        callbacks.onInsertToChat(payload)
                    }
                    2 -> {
                        callbacks.onCopyText("File Path", file.absolutePath)
                        Toast.makeText(context, context.getString(R.string.agy_toast_copied_short), Toast.LENGTH_SHORT).show()
                    }
                    3 -> shareFile(context, file)
                    4 -> {
                        AntigravityDialogHelper.showConfirmDialog(
                            context = context,
                            title = context.getString(R.string.agy_btn_remove),
                            message = context.getString(R.string.agy_files_confirm_delete, file.name),
                            positiveLabel = context.getString(R.string.agy_btn_remove),
                            destructive = true,
                            onConfirm = {
                                runCatching { if (file.isDirectory) file.deleteRecursively() else file.delete() }
                                renderDir()
                            }
                        )
                    }
                }
            }
        }

        val dateFmt = SimpleDateFormat("MM/dd HH:mm", Locale.US)

        renderDir = {
            txtPath.text = currentDir.absolutePath.replace(AntigravityEngine.HOME_DIR, "~")
            listContainer.removeAllViews()
            val entries = runCatching { currentDir.listFiles()?.toList().orEmpty() }.getOrDefault(emptyList())
                .filter { f -> (showHidden || !f.name.startsWith(".")) }
                .filter { f -> filterQuery.isEmpty() || f.name.contains(filterQuery, ignoreCase = true) }
                .sortedWith(compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase(Locale.US) })

            if (entries.isEmpty()) {
                listContainer.addView(TextView(context).apply {
                    text = context.getString(R.string.agy_files_empty)
                    textSize = 12.5f
                    setTextColor(agy.mutedForeground)
                    gravity = Gravity.CENTER
                    setPadding(0, (24 * dp).toInt(), 0, (24 * dp).toInt())
                })
            } else {
                for (entry in entries.take(250)) {
                    val row = LinearLayout(context).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        background = agy.flatMutedTileDrawable(dp, 10f)
                        setPadding((10 * dp).toInt(), (9 * dp).toInt(), (10 * dp).toInt(), (9 * dp).toInt())
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply { bottomMargin = (4 * dp).toInt() }
                        setOnClickListener {
                            ControlCenterMotion.performTickHaptic(it)
                            if (entry.isDirectory) {
                                currentDir = entry
                                filterQuery = ""
                                searchInput.setText("")
                                renderDir()
                            } else {
                                showFilePreview(context, entry, callbacks)
                            }
                        }
                        setOnLongClickListener {
                            ControlCenterMotion.performTickHaptic(it)
                            showFileActions(entry)
                            true
                        }
                    }

                    val ext = entry.extension.lowercase(Locale.US)
                    val iconRes = when {
                        entry.isDirectory -> R.drawable.ic_agy_folder
                        ext in IMAGE_EXTS -> R.drawable.ic_agy_file_image
                        ext in CODE_EXTS -> R.drawable.ic_agy_file_code
                        ext in TEXT_EXTS -> R.drawable.ic_agy_file_text
                        ext in ARCHIVE_EXTS -> R.drawable.ic_agy_file_archive
                        else -> R.drawable.ic_agy_file_generic
                    }
                    val iconBox = LinearLayout(context).apply {
                        gravity = Gravity.CENTER
                        background = GradientDrawable().apply {
                            shape = GradientDrawable.RECTANGLE
                            cornerRadius = 9f * dp
                            setColor(if (entry.isDirectory) agy.secondary else agy.background)
                        }
                        layoutParams = LinearLayout.LayoutParams((32 * dp).toInt(), (32 * dp).toInt()).apply {
                            marginEnd = (10 * dp).toInt()
                        }
                        addView(ImageView(context).apply {
                            setImageResource(iconRes)
                            imageTintList = ColorStateList.valueOf(
                                if (entry.isDirectory) agy.foreground else agy.secondaryForeground
                            )
                            layoutParams = LinearLayout.LayoutParams((17 * dp).toInt(), (17 * dp).toInt())
                        })
                    }
                    row.addView(iconBox)

                    val col = LinearLayout(context).apply {
                        orientation = LinearLayout.VERTICAL
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    }
                    col.addView(TextView(context).apply {
                        text = entry.name
                        textSize = 13f
                        setTextColor(agy.foreground)
                        setTypeface(Typeface.DEFAULT, if (entry.isDirectory) Typeface.BOLD else Typeface.NORMAL)
                        textDirection = View.TEXT_DIRECTION_LTR
                        textAlignment = View.TEXT_ALIGNMENT_VIEW_START
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.MIDDLE
                    })
                    val meta = if (entry.isDirectory) {
                        dateFmt.format(Date(entry.lastModified()))
                    } else {
                        "${formatBytes(entry.length())}  ·  ${dateFmt.format(Date(entry.lastModified()))}"
                    }
                    col.addView(TextView(context).apply {
                        text = meta
                        textSize = 10.5f
                        setTextColor(agy.mutedForeground)
                        textDirection = View.TEXT_DIRECTION_LTR
                        textAlignment = View.TEXT_ALIGNMENT_VIEW_START
                    })
                    row.addView(col)

                    if (!entry.isDirectory) {
                        row.addView(ImageButton(context).apply {
                            setImageResource(R.drawable.ic_agy_more_vert)
                            imageTintList = ColorStateList.valueOf(agy.secondaryForeground)
                            background = agy.dockTileRippleDrawable(dp)
                            contentDescription = "Actions"
                            val p = (6 * dp).toInt()
                            setPadding(p, p, p, p)
                            layoutParams = LinearLayout.LayoutParams((28 * dp).toInt(), (28 * dp).toInt()).apply {
                                marginStart = (4 * dp).toInt()
                            }
                            setOnClickListener { showFileActions(entry) }
                        })
                    }
                    listContainer.addView(row)
                }
            }
        }

        val maxH = (context.resources.displayMetrics.heightPixels * 0.48f).toInt()
        val scroll = object : ScrollView(context) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                super.onMeasure(widthMeasureSpec, View.MeasureSpec.makeMeasureSpec(maxH, View.MeasureSpec.AT_MOST))
            }
        }.apply {
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(listContainer)
        }
        root.addView(scroll)

        renderDir()
        AntigravityFontManager.applyToViewTree(root, context)

        dlg = AntigravityDialogHelper.builder(context)
            .setView(root)
            .create()
        dlg.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dlg.window?.setWindowAnimations(R.style.AgyDialogAnimation)
        dlg.setOnShowListener {
            dlg.window?.setBackgroundDrawableResource(android.R.color.transparent)
            dlg.window?.setWindowAnimations(R.style.AgyDialogAnimation)
        }
        dlg.show()
        return dlg
    }

    private fun showFilePreview(context: Context, file: File, callbacks: Callbacks) {
        val agy = AgyPalette.resolve(context)
        val dp = context.resources.displayMetrics.density
        lateinit var dlg: AlertDialog

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 18f * dp
                setColor(agy.card)
                setStroke((1f * dp).roundToInt().coerceAtLeast(1), agy.cardBorder)
            }
            setPadding((14 * dp).toInt(), (12 * dp).toInt(), (14 * dp).toInt(), (12 * dp).toInt())
        }

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, (8 * dp).toInt())
            addView(TextView(context).apply {
                text = file.name
                textSize = 14.5f
                setTypeface(Typeface.DEFAULT, Typeface.BOLD)
                setTextColor(agy.foreground)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.MIDDLE
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            addView(ImageButton(context).apply {
                setImageResource(R.drawable.ic_agy_close)
                imageTintList = ColorStateList.valueOf(agy.secondaryForeground)
                background = agy.dockTileRippleDrawable(dp)
                val p = (6 * dp).toInt()
                setPadding(p, p, p, p)
                layoutParams = LinearLayout.LayoutParams((30 * dp).toInt(), (30 * dp).toInt())
                setOnClickListener { dlg.dismiss() }
            })
        }
        root.addView(header)

        val ext = file.extension.lowercase(Locale.US)
        val maxH = (context.resources.displayMetrics.heightPixels * 0.50f).toInt()
        if (ext in IMAGE_EXTS && file.length() <= 15L * 1024L * 1024L) {
            val bmp = runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
            if (bmp != null) {
                root.addView(ImageView(context).apply {
                    setImageBitmap(bmp)
                    adjustViewBounds = true
                    maxHeight = maxH
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = (10 * dp).toInt() }
                })
            }
        } else {
            val previewText = runCatching {
                val maxRead = 64 * 1024
                val bytes = file.inputStream().use { ins ->
                    val buf = ByteArray(maxRead)
                    val n = ins.read(buf)
                    if (n > 0) buf.copyOf(n) else ByteArray(0)
                }
                val isBinary = bytes.take(512).any { it == 0.toByte() }
                if (isBinary) {
                    "Binary file (${formatBytes(file.length())})\n${file.absolutePath}"
                } else {
                    val s = String(bytes, Charsets.UTF_8)
                    if (file.length() > maxRead) "$s\n\n… (truncated at 64 KB)" else s
                }
            }.getOrDefault("Unable to preview file")

            val tv = TextView(context).apply {
                text = previewText
                textSize = 11.5f
                typeface = AntigravityFontManager.resolveTerminalTypeface(context)
                setTextColor(agy.foreground)
                setBackgroundColor(agy.syntaxBg)
                setPadding((10 * dp).toInt(), (10 * dp).toInt(), (10 * dp).toInt(), (10 * dp).toInt())
                setTextIsSelectable(true)
                textDirection = View.TEXT_DIRECTION_LTR
            }
            val scroll = object : ScrollView(context) {
                override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                    super.onMeasure(widthMeasureSpec, View.MeasureSpec.makeMeasureSpec(maxH, View.MeasureSpec.AT_MOST))
                }
            }.apply {
                addView(tv)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (10 * dp).toInt() }
            }
            root.addView(scroll)
        }

        val btnRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        btnRow.addView(TextView(context).apply {
            text = context.getString(R.string.agy_files_action_copy_path)
            textSize = 12f
            setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(agy.secondaryForeground)
            gravity = Gravity.CENTER
            background = agy.secondaryButtonDrawable(dp, 10f)
            setPadding((10 * dp).toInt(), (9 * dp).toInt(), (10 * dp).toInt(), (9 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = (6 * dp).toInt()
            }
            setOnClickListener {
                callbacks.onCopyText("File Path", file.absolutePath)
                Toast.makeText(context, context.getString(R.string.agy_toast_copied_short), Toast.LENGTH_SHORT).show()
            }
        })
        btnRow.addView(TextView(context).apply {
            text = context.getString(R.string.agy_files_action_share)
            textSize = 12f
            setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(agy.primaryForeground)
            gravity = Gravity.CENTER
            background = agy.primaryButtonDrawable(dp, 10f)
            setPadding((10 * dp).toInt(), (9 * dp).toInt(), (10 * dp).toInt(), (9 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { shareFile(context, file) }
        })
        root.addView(btnRow)

        dlg = AntigravityDialogHelper.builder(context).setView(root).create()
        dlg.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dlg.window?.setWindowAnimations(R.style.AgyDialogAnimation)
        dlg.show()
    }

    private fun shareFile(context: Context, file: File) {
        runCatching {
            val uri = FileProvider.getUriForFile(context, "${BuildConfig.APPLICATION_ID}.fileprovider", file)
            val mime = AntigravityFileHelper.inferMimeType(file.name) ?: "*/*"
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, file.name))
        }.onFailure {
            Toast.makeText(context, it.message ?: "Unable to share", Toast.LENGTH_SHORT).show()
        }
    }

    private fun formatBytes(bytes: Long): String = when {
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
        bytes < 1024L * 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
        else -> String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
    }
}
