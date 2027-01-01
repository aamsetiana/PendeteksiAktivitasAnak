package id.penjagaanak.child.protection

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.penjagaanak.core.ui.component.BannerTone
import id.penjagaanak.core.ui.component.PenjagaOutlinedButton
import id.penjagaanak.core.ui.component.PenjagaPrimaryButton
import id.penjagaanak.core.ui.component.StatusBanner
import id.penjagaanak.core.ui.theme.Space

/**
 * Layar gerbang PIN orang tua untuk melindungi pengaturan keamanan dan pencopotan
 * aplikasi (`PRD.md` FR-11 AC2, `RANCANGAN.md` §3.4, `DESIGN.md` §1-§6).
 */
@Composable
fun PinGateScreen(
    onUnlocked: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PinGateViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LifecycleResumeEffect(Unit) {
        viewModel.refreshStatus()
        onPauseOrDispose { }
    }

    LaunchedEffect(state.isUnlocked) {
        if (state.isUnlocked) {
            onUnlocked()
        }
    }

    BackHandler(onBack = onCancel)

    PinGateContent(
        state = state,
        onCodeChanged = viewModel::onCodeChanged,
        onSelectMode = viewModel::selectMode,
        onSubmit = viewModel::submit,
        onCancel = onCancel,
        modifier = modifier,
    )
}

@Composable
internal fun PinGateContent(
    state: PinGateUiState,
    onCodeChanged: (String) -> Unit,
    onSelectMode: (PinGateMode) -> Unit,
    onSubmit: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .imePadding()
            .padding(horizontal = Space.screenH, vertical = Space.xxl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Space.xl),
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Outlined.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(32.dp),
            )
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Space.sm),
        ) {
            Text(
                text = if (state.mode == PinGateMode.PIN) {
                    "Masukkan PIN orang tua"
                } else {
                    "Masukkan kode OTP orang tua"
                },
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                text = if (state.mode == PinGateMode.PIN) {
                    "Pengaturan perlindungan hanya bisa dibuka oleh orang tua dengan PIN 6 angka."
                } else {
                    "Gunakan kode sekali pakai dari HP orang tua untuk membuka pengaturan ini."
                },
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }

        if (state.otpAvailable) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Space.sm, Alignment.CenterHorizontally),
            ) {
                ModeChip(
                    label = "PIN orang tua",
                    selected = state.mode == PinGateMode.PIN,
                    onClick = { onSelectMode(PinGateMode.PIN) },
                )
                ModeChip(
                    label = "Kode OTP",
                    selected = state.mode == PinGateMode.OTP,
                    onClick = { onSelectMode(PinGateMode.OTP) },
                )
            }
        }

        if (state.mode == PinGateMode.PIN && !state.pinConfigured) {
            StatusBanner(
                tone = BannerTone.WARNING,
                title = "PIN orang tua belum diatur",
                message = "Hubungkan dan atur PIN lewat HP orang tua sebelum pengaturan perlindungan bisa dibuka.",
            )
        }

        if (state.isLockedOut) {
            val escalationText = if (state.escalated) {
                " Beberapa percobaan gagal terdeteksi; orang tua perlu meninjau perangkat ini."
            } else {
                ""
            }
            StatusBanner(
                tone = BannerTone.LOCKED,
                title = "Terkunci sementara",
                message = "Terlalu banyak percobaan salah. Coba lagi dalam ${formatLockoutRemaining(state.lockedRemainingMs)}.$escalationText",
            )
        } else if (state.errorMessage != null) {
            StatusBanner(
                tone = BannerTone.LOCKED,
                title = "Kode tidak sesuai",
                message = state.errorMessage,
            )
        }

        MaskedPinField(
            value = state.code,
            onValueChange = onCodeChanged,
            enabled = !state.isVerifying && !state.isLockedOut &&
                (if (state.mode == PinGateMode.PIN) state.pinConfigured else state.otpAvailable),
            isError = state.errorMessage != null && !state.isLockedOut,
            onDone = {
                if (state.canSubmit) {
                    onSubmit()
                }
            },
        )

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(Space.md),
        ) {
            PenjagaPrimaryButton(
                text = if (state.isVerifying) "Memeriksa..." else "Verifikasi",
                onClick = onSubmit,
                enabled = state.canSubmit,
            )
            PenjagaOutlinedButton(
                text = "Kembali",
                onClick = onCancel,
            )
        }
    }
}

@Composable
private fun ModeChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        leadingIcon = if (selected) {
            {
                Icon(
                    imageVector = Icons.Outlined.Check,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
            }
        } else {
            null
        },
        modifier = Modifier.heightIn(min = Space.touchTarget),
    )
}

/**
 * Kolom PIN 6 angka tersembunyi (titik kontras tinggi, tidak pernah menampilkan
 * digit asli agar aman dari pengintaian bahu).
 */
@Composable
private fun MaskedPinField(
    value: String,
    onValueChange: (String) -> Unit,
    enabled: Boolean,
    isError: Boolean,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }

    BasicTextField(
        value = value,
        onValueChange = { raw ->
            onValueChange(raw.filter { it in '0'..'9' }.take(Pbkdf2PinHasher.PIN_LENGTH))
        },
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            .semantics {
                contentDescription = "Kotak kode 6 angka. Terisi ${value.length} dari ${Pbkdf2PinHasher.PIN_LENGTH} angka."
            },
        enabled = enabled,
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.NumberPassword,
            imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        cursorBrush = SolidColor(Color.Transparent),
        textStyle = TextStyle(color = Color.Transparent),
        decorationBox = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Space.sm),
            ) {
                repeat(Pbkdf2PinHasher.PIN_LENGTH) { index ->
                    val filled = index < value.length
                    val active = focused && index == value.length.coerceAtMost(Pbkdf2PinHasher.PIN_LENGTH - 1)
                    val borderColor = when {
                        isError -> MaterialTheme.colorScheme.error
                        active -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.outline
                    }
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 56.dp),
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        border = BorderStroke(
                            width = if (active || isError) 2.dp else 1.dp,
                            color = borderColor,
                        ),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (filled) {
                                Box(
                                    modifier = Modifier
                                        .size(14.dp)
                                        .background(MaterialTheme.colorScheme.onSurface, CircleShape),
                                )
                            }
                        }
                    }
                }
            }
        },
    )
}
