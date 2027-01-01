package dev.sovkey.app.ui

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.print.PrintAttributes
import android.print.PrintManager
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object EmergencySheetHelper {

    // Retain temporary WebView reference until print job starts so Android doesn't GC it mid-load
    private var activeWebView: WebView? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var timeoutRunnable: Runnable? = null

    private fun releaseWebView(target: WebView?, destroy: Boolean) {
        timeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        timeoutRunnable = null
        if (target == null || activeWebView === target) {
            val prev = activeWebView
            activeWebView = null
            if (destroy && prev != null) {
                try {
                    prev.stopLoading()
                    prev.destroy()
                } catch (_: Exception) {}
            }
        }
    }

    fun printSheet(
        context: Context,
        isRussian: Boolean,
        itemCount: Int,
        webdavUrl: String
    ) {
        val dateStr = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault()).format(Date())
        val safeUrl = webdavUrl
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")

        val html = if (isRussian) {
            """
            <!DOCTYPE html><html lang="ru"><head><meta charset="utf-8"><style>
              body { font-family: -apple-system, Roboto, sans-serif; color: #0f172a; padding: 24px; line-height: 1.5; }
              .hdr { border-bottom: 2px solid #2563eb; padding-bottom: 12px; margin-bottom: 18px; display: flex; justify-content: space-between; align-items: baseline; }
              h1 { margin: 0; font-size: 22px; color: #1e3a8a; }
              .meta { font-size: 12px; color: #475569; }
              .box { border: 1.5px solid #cbd5e1; border-radius: 10px; padding: 14px; margin-bottom: 14px; }
              .box h2 { margin: 0 0 8px 0; font-size: 14px; text-transform: uppercase; letter-spacing: 0.4px; color: #2563eb; }
              .line { border-bottom: 1px dashed #64748b; height: 28px; margin-top: 4px; }
              .warn { background: #fef3c7; border: 1px solid #f59e0b; border-radius: 8px; padding: 10px 12px; font-size: 12.5px; margin-bottom: 14px; }
              ol { margin: 6px 0 0 18px; padding: 0; font-size: 13px; }
              li { margin-bottom: 5px; }
            </style></head><body>
              <div class="hdr">
                <h1>SovKey — Аварийная карточка восстановления</h1>
                <div class="meta">Дата: $dateStr • Записей: $itemCount</div>
              </div>
              <div class="warn">
                <strong>Важно:</strong> мастер-пароль НИКОГДА не печатается автоматически. Впишите его от руки ручкой после печати и храните лист в надёжном месте (вместе с копией файла <code>sovkey-vault.skdb</code>).
              </div>
              <div class="box">
                <h2>1. Мастер-пароль (вписать от руки)</h2>
                <div class="line"></div>
                <div class="line"></div>
              </div>
              <div class="box">
                <h2>2. Где хранятся зашифрованные резервные копии (.skdb)</h2>
                <div><strong>WebDAV:</strong> ${safeUrl.ifBlank { "Не настроен (локальный бэкап / QR)" }}</div>
                <div style="margin-top:8px;"><strong>Флешка / облако / папка:</strong></div>
                <div class="line"></div>
              </div>
              <div class="box">
                <h2>3. Как восстановить доступ</h2>
                <ol>
                  <li>Установите расширение <strong>SovKey</strong> в браузер (Brave / Firefox) или приложение <strong>SovKey Android</strong>.</li>
                  <li>На первом экране выберите <strong>«Восстановить из резервной копии»</strong> и укажите последний файл <code>.skdb</code>.</li>
                  <li>Введите мастер-пароль из блока №1 — все пароли, 2FA-коды, теги и Passkey восстановятся в полном объёме.</li>
                </ol>
              </div>
            </body></html>
            """.trimIndent()
        } else {
            """
            <!DOCTYPE html><html lang="en"><head><meta charset="utf-8"><style>
              body { font-family: -apple-system, Roboto, sans-serif; color: #0f172a; padding: 24px; line-height: 1.5; }
              .hdr { border-bottom: 2px solid #2563eb; padding-bottom: 12px; margin-bottom: 18px; display: flex; justify-content: space-between; align-items: baseline; }
              h1 { margin: 0; font-size: 22px; color: #1e3a8a; }
              .meta { font-size: 12px; color: #475569; }
              .box { border: 1.5px solid #cbd5e1; border-radius: 10px; padding: 14px; margin-bottom: 14px; }
              .box h2 { margin: 0 0 8px 0; font-size: 14px; text-transform: uppercase; letter-spacing: 0.4px; color: #2563eb; }
              .line { border-bottom: 1px dashed #64748b; height: 28px; margin-top: 4px; }
              .warn { background: #fef3c7; border: 1px solid #f59e0b; border-radius: 8px; padding: 10px 12px; font-size: 12.5px; margin-bottom: 14px; }
              ol { margin: 6px 0 0 18px; padding: 0; font-size: 13px; }
              li { margin-bottom: 5px; }
            </style></head><body>
              <div class="hdr">
                <h1>SovKey — Emergency Recovery Sheet</h1>
                <div class="meta">Date: $dateStr • Entries: $itemCount</div>
              </div>
              <div class="warn">
                <strong>Security Note:</strong> Your master password is NEVER printed automatically. Write it down by hand after printing and store this sheet safely alongside your encrypted <code>sovkey-vault.skdb</code> backup.
              </div>
              <div class="box">
                <h2>1. Master Password (write by hand)</h2>
                <div class="line"></div>
                <div class="line"></div>
              </div>
              <div class="box">
                <h2>2. Encrypted Backup Locations (.skdb)</h2>
                <div><strong>WebDAV:</strong> ${safeUrl.ifBlank { "Not configured (Local / QR sync)" }}</div>
                <div style="margin-top:8px;"><strong>USB / Cloud / Folder:</strong></div>
                <div class="line"></div>
              </div>
              <div class="box">
                <h2>3. Recovery Steps</h2>
                <ol>
                  <li>Install the <strong>SovKey</strong> browser extension or <strong>SovKey Android</strong> app.</li>
                  <li>Tap <strong>"Restore from backup"</strong> and select your latest <code>.skdb</code> file.</li>
                  <li>Enter the master password from Section 1 to restore all logins, 2FA codes, tags, and Passkeys.</li>
                </ol>
              </div>
            </body></html>
            """.trimIndent()
        }

        releaseWebView(null, destroy = true)
        val wv = WebView(context).apply {
            settings.javaScriptEnabled = false
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.domStorageEnabled = false
        }
        activeWebView = wv
        val timeout = Runnable { releaseWebView(wv, destroy = true) }
        timeoutRunnable = timeout
        mainHandler.postDelayed(timeout, 15_000L)

        wv.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = true
            override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                releaseWebView(wv, destroy = true)
            }
            override fun onPageFinished(view: WebView?, url: String?) {
                val pm = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
                if (pm == null) {
                    releaseWebView(wv, destroy = true)
                    return
                }
                try {
                    val adapter = wv.createPrintDocumentAdapter("SovKey-Emergency-Sheet")
                    pm.print("SovKey Emergency Sheet", adapter, PrintAttributes.Builder().build())
                    releaseWebView(wv, destroy = false)
                } catch (_: Exception) {
                    releaseWebView(wv, destroy = true)
                }
            }
        }
        wv.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null)
    }
}
