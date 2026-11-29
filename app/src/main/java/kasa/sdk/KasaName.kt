package kasa.sdk

import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Kasa'da girilen kullanıcı adı (arka planda bir kez okunur). Kasa yoksa ya da ad boşsa null. */
@Composable
fun rememberUserName(): String? {
    val ctx = LocalContext.current
    return produceState<String?>(null) { value = withContext(Dispatchers.IO) { runCatching { KasaSdk.userName(ctx) }.getOrNull() } }.value
}
