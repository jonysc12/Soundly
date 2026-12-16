package com.soundly.ui.screens.accounts

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.soundly.MainActivity
import kotlinx.coroutines.flow.MutableStateFlow

/** Compatibility entry point. Account UI is always hosted by HomeScreen. */
class AccountCenterActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        startActivity(mainIntent(this).apply { intent.extras?.let(::putExtras) })
        finish()
    }

    companion object {
        private fun mainIntent(context: Context) = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

        fun createManageIntent(context: Context): Intent = mainIntent(context).apply {
            putExtra(AccountProfileTargetCodec.EXTRA_START_MODE, AccountProfileTargetCodec.START_MANAGE)
        }

        fun createProfileIntent(context: Context, target: AccountProfileTarget): Intent = mainIntent(context).apply {
            putExtra(AccountProfileTargetCodec.EXTRA_START_MODE, AccountProfileTargetCodec.START_PROFILE)
            putExtra(AccountProfileTargetCodec.EXTRA_PROFILE_KIND, AccountProfileTargetCodec.encodeKind(target))
            putExtra(AccountProfileTargetCodec.EXTRA_ACCOUNT_ID, (target as? AccountProfileTarget.YouTubeAccount)?.accountId)
        }
    }
}

object AccountCenterLaunchRequests {
    val pending = MutableStateFlow<AccountCenterRoute?>(null)

    fun accept(intent: Intent) {
        if (!intent.hasExtra(AccountProfileTargetCodec.EXTRA_START_MODE)) return
        pending.value = AccountProfileTargetCodec.decodeStartRoute(
            intent.getStringExtra(AccountProfileTargetCodec.EXTRA_START_MODE),
            intent.getStringExtra(AccountProfileTargetCodec.EXTRA_PROFILE_KIND),
            intent.getStringExtra(AccountProfileTargetCodec.EXTRA_ACCOUNT_ID),
        )
        intent.removeExtra(AccountProfileTargetCodec.EXTRA_START_MODE)
    }
}
