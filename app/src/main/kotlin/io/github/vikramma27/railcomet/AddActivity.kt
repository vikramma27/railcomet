package io.github.vikramma27.railcomet

import android.app.Activity
import android.content.Intent
import android.os.Bundle

/** "Add to Railcomet" in the menu that appears over selected words, in the browser as well as in messages and mail. It shows nothing itself and only passes the words on. */
class AddActivity : Activity() {
    override fun onCreate(saved: Bundle?) {
        super.onCreate(saved); val s = intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()
        if (!s.isNullOrBlank()) startActivity(Intent(this, MainActivity::class.java).setAction(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, s.take(60_000)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); finish()
    }
}
