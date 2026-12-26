package id.penjagaanak.child.onboarding

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Apakah orang tua sudah melewati layar onboarding izin.
 *
 * **Mengapa perlu disimpan:** tanpa penanda ini, layar onboarding muncul setiap
 * kali aplikasi dibuka selama izin Akses penggunaan belum diberikan — termasuk
 * setelah orang tua sengaja memilih "Lanjut tanpa izin". Layar yang tidak bisa
 * dilewati akan membuat aplikasi tidak bisa dipakai sama sekali.
 *
 * Disimpan di perangkat saja (bukan server): ini keadaan alur layar, bukan data
 * anak, dan tidak perlu diketahui HP orang tua.
 */
interface OnboardingStore {
    val completed: Flow<Boolean>
    fun isCompleted(): Boolean
    suspend fun setCompleted(completed: Boolean)
}

@Singleton
class PrefsOnboardingStore @Inject constructor(
    @ApplicationContext context: Context,
) : OnboardingStore {

    private val prefs = context.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)
    private val state = MutableStateFlow(prefs.getBoolean(KEY_DONE, false))

    override val completed: Flow<Boolean> = state.asStateFlow()

    override fun isCompleted(): Boolean = prefs.getBoolean(KEY_DONE, false)

    override suspend fun setCompleted(completed: Boolean) {
        // apply(), bukan commit(): penulisan ke disk terjadi di latar belakang
        // sehingga layar tidak tersendat, sedangkan nilai di memori langsung
        // berubah sehingga pembacaan berikutnya di proses ini sudah melihatnya.
        // Bila proses mati sebelum disk selesai, akibatnya paling buruk layar
        // onboarding muncul sekali lagi — bukan data yang hilang.
        prefs.edit().putBoolean(KEY_DONE, completed).apply()
        state.value = completed
    }

    private companion object {
        const val FILE_NAME = "penjaga_onboarding"
        const val KEY_DONE = "done"
    }
}
