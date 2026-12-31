package ru.anidesk.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import ru.anidesk.app.core.provider.YummyAnimeProvider
import ru.anidesk.app.core.provider.YummyAuthStore
import ru.anidesk.app.ui.theme.AltBackground
import ru.anidesk.app.ui.theme.MainText
import ru.anidesk.app.ui.theme.PlayerRed
import ru.anidesk.app.ui.theme.SecondaryText
import ru.anidesk.app.ui.theme.ThirdText

@Composable
fun AuthEntryScreen(
    anixartLoggedIn: Boolean,
    yummyLoggedIn: Boolean,
    onAnixart: () -> Unit,
    onYummy: () -> Unit,
    onSkip: () -> Unit,
    onContinue: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "AniDesk",
            fontSize = 42.sp,
            fontWeight = FontWeight.Bold,
            color = MainText,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = "Выберите сервис для входа. Аккаунты Anixart и YummyAnime хранятся раздельно.",
            fontSize = 15.sp,
            color = SecondaryText,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(30.dp))
        ChoiceButton(
            title = if (anixartLoggedIn) "Anixart — сменить аккаунт" else "Anixart",
            description = if (anixartLoggedIn) "Аккаунт Anixart уже подключён" else "Войти в аккаунт Anixart",
            onClick = onAnixart,
        )
        Spacer(Modifier.height(12.dp))
        ChoiceButton(
            title = if (yummyLoggedIn) "YummyAnime — сменить аккаунт" else "YummyAnime",
            description = if (yummyLoggedIn) "Аккаунт YummyAnime уже подключён" else "Войти в аккаунт YummyAnime",
            onClick = onYummy,
        )
        Spacer(Modifier.height(12.dp))
        if (anixartLoggedIn || yummyLoggedIn) {
            ChoiceButton(
                title = "Продолжить",
                description = "Перейти в приложение с текущими аккаунтами",
                onClick = onContinue,
            )
        } else {
            ChoiceButton(
                title = "Пропустить",
                description = "Войти позже, просмотр без аккаунта",
                onClick = onSkip,
            )
        }
    }
}

@Composable
fun YummyLoginScreen(
    yummyProvider: YummyAnimeProvider,
    yummyAuthStore: YummyAuthStore,
    onBack: () -> Unit,
    onLoggedIn: () -> Unit,
) {
    var login by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    fun submit() {
        if (login.isBlank() || password.isBlank()) {
            error = "Введите логин и пароль"
            return
        }
        error = null
        loading = true
        scope.launch {
            try {
                val res = yummyProvider.signIn(login.trim(), password)
                when (res.code) {
                    0 -> {
                        val token = res.profileToken
                        val profile = res.profile
                        if (token != null && profile != null) {
                            yummyAuthStore.save(
                                token = token.token,
                                profileId = profile.id,
                                login = profile.login,
                                avatar = profile.avatar,
                            )
                            onLoggedIn()
                        } else {
                            error = "Некорректный ответ сервера"
                        }
                    }
                    2 -> error = "Неверный логин"
                    3 -> error = "Неверный пароль"
                    else -> error = "Ошибка авторизации (код ${res.code})"
                }
            } catch (e: Exception) {
                error = e.networkAwareMessage("Сеть недоступна:")
            } finally {
                loading = false
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "YummyAnime",
            fontSize = 36.sp,
            fontWeight = FontWeight.Bold,
            color = MainText,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Вход в аккаунт YummyAnime",
            fontSize = 15.sp,
            color = SecondaryText,
        )
        Spacer(Modifier.height(28.dp))
        OutlinedTextField(
            value = login,
            onValueChange = {
                login = it
                error = null
            },
            label = { Text("Логин или email") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(8.dp),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = PlayerRed,
                cursorColor = PlayerRed,
            ),
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = password,
            onValueChange = {
                password = it
                error = null
            },
            label = { Text("Пароль") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(8.dp),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = PlayerRed,
                cursorColor = PlayerRed,
            ),
        )
        if (error != null) {
            Spacer(Modifier.height(12.dp))
            Text(
                text = error!!,
                color = Color(0xFFDD1B1B),
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.height(22.dp))
        Button(
            onClick = ::submit,
            enabled = !loading,
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp),
            shape = RoundedCornerShape(8.dp),
            colors = ButtonDefaults.buttonColors(containerColor = PlayerRed),
        ) {
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(22.dp),
                    color = Color.White,
                    strokeWidth = 2.dp,
                )
            } else {
                Text("Войти", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        Spacer(Modifier.height(12.dp))
        TextButton(onClick = onBack, enabled = !loading) {
            Text("← Назад", color = SecondaryText, fontSize = 14.sp)
        }
    }
}

@Composable
private fun ChoiceButton(
    title: String,
    description: String?,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(8.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(AltBackground)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = title,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            color = MainText,
        )
        if (description != null) {
            Text(
                text = description,
                fontSize = 13.sp,
                color = ThirdText,
            )
        }
    }
}
