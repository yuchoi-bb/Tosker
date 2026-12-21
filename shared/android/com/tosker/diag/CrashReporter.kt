package com.tosker.diag

import android.content.Context
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 앱이 갑자기 닫힐 때 그 이유를 남겨 둔다.
 *
 * 안드로이드는 처리되지 않은 오류가 나면 아무 설명 없이 앱을 닫는다.
 * 그러면 무엇이 잘못됐는지 알 길이 없으므로, 여기서 받아 적어 두고
 * 다음에 앱을 열 때 보여 준다.
 *
 * Tosker와 Nautilus가 같이 쓴다.
 */
object CrashReporter {

    private const val PREFS = "tosker_crash"
    private const val KEY_REPORT = "last_report"

    /** 앱이 시작될 때 한 번 불러 둔다. */
    fun install(context: Context) {
        val appContext = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()

        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { save(appContext, error) }
            // 원래 하던 대로 넘겨 준다. 그래야 평소처럼 종료된다.
            previous?.uncaughtException(thread, error)
        }
    }

    private fun save(context: Context, error: Throwable) {
        val stack = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
        val when0 = SimpleDateFormat("MM.dd HH:mm", Locale.KOREA).format(Date())

        // 전체 스택은 길어서 화면에 다 못 넣는다. 우리 코드 줄만 추린다.
        val mine = stack.lineSequence()
            .filter { it.contains("com.tosker") || it.contains("com.nautilus") }
            .take(6)
            .joinToString("\n") { it.trim() }

        val report = buildString {
            append("[$when0] ")
            append(error.javaClass.simpleName)
            error.message?.let { append(": ").append(it.take(300)) }
            if (mine.isNotBlank()) append("\n\n").append(mine)
        }

        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_REPORT, report).apply()
    }

    /** 남아 있는 오류 내용을 꺼내고 지운다. 없으면 null. */
    fun take(context: Context): String? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val report = prefs.getString(KEY_REPORT, null)
        if (report != null) prefs.edit().remove(KEY_REPORT).apply()
        return report?.takeIf { it.isNotBlank() }
    }
}
