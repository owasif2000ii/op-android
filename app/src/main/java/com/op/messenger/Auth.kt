package com.op.messenger

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

private enum class Step {
    WELCOME, PHONE, NAME, USERNAME, EMAIL, PASSWORD, CODE,
    LOGIN_PHONE, LOGIN_PASS, PIN, FORGOT_PHONE, NEW_PASS
}

@Composable
fun AuthFlow(onLogin: (String, JSONObject) -> Unit) {
    var step by remember { mutableStateOf(Step.WELCOME) }
    var phone by remember { mutableStateOf("") }
    var first by remember { mutableStateOf("") }
    var last by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var agree by remember { mutableStateOf(false) }
    var forgot by remember { mutableStateOf(false) }
    var masked by remember { mutableStateOf("") }
    var legal by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var verified by remember { mutableStateOf(false) }
    var resendIn by remember { mutableIntStateOf(60) }
    val shake = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()

    fun go(s: Step) { error = ""; step = s }

    fun run(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = ""
        scope.launch {
            try {
                block()
            } catch (e: Exception) {
                error = e.message ?: "Something went wrong"
                if (step == Step.CODE) {
                    code = ""
                    for (x in listOf(30f, -30f, 20f, -20f, 0f)) shake.animateTo(x, tween(50))
                }
            } finally {
                busy = false
            }
        }
    }

    fun check(field: String, value: String, next: Step) = run {
        Api.post("signup/check", JSONObject().put("field", field).put("value", value))
        go(next)
    }

    suspend fun sendCode() {
        if (forgot) {
            masked = Api.post("forgot", JSONObject().put("phone", phone)).optString("email")
        } else {
            Api.post(
                "signup/start", JSONObject().put("phone", phone).put("first", first)
                    .put("last", last).put("username", username).put("email", email)
                    .put("password", password).put("agree", agree)
            )
            masked = email
        }
        code = ""
        resendIn = 60
    }

    suspend fun login() {
        val r = Api.post("login", JSONObject().put("phone", phone).put("password", password).put("pin", pin))
        if (r.optBoolean("twoStep")) go(Step.PIN)
        else onLogin(r.getString("token"), r.getJSONObject("user"))
    }

    fun verify() = run {
        if (forgot) {
            Api.post("forgot/verify", JSONObject().put("phone", phone).put("password", password).put("code", code))
            verified = true
            delay(900)
            verified = false
            forgot = false
            password = ""
            go(Step.LOGIN_PASS)
        } else {
            val r = Api.post("signup/verify", JSONObject().put("email", email).put("code", code))
            verified = true
            delay(900)
            onLogin(r.getString("token"), r.getJSONObject("user"))
        }
    }

    LaunchedEffect(step, resendIn) {
        if (step == Step.CODE && resendIn > 0) {
            delay(1000)
            resendIn--
        }
    }

    BackHandler(enabled = legal != null || step != Step.WELCOME) {
        if (legal != null) legal = null
        else if (!busy) go(
            when (step) {
                Step.NAME -> Step.PHONE
                Step.USERNAME -> Step.NAME
                Step.EMAIL -> Step.USERNAME
                Step.PASSWORD -> Step.EMAIL
                Step.CODE -> if (forgot) Step.NEW_PASS else Step.PASSWORD
                Step.LOGIN_PASS -> Step.LOGIN_PHONE
                Step.PIN, Step.FORGOT_PHONE -> Step.LOGIN_PASS
                Step.NEW_PASS -> Step.FORGOT_PHONE
                else -> Step.WELCOME
            }
        )
    }

    legal?.let { page ->
        LegalScreen(page) { legal = null }
        return
    }

    AnimatedContent(
        targetState = step,
        transitionSpec = {
            (slideInHorizontally { it / 2 } + fadeIn()) togetherWith (slideOutHorizontally { -it / 2 } + fadeOut())
        },
        label = "step"
    ) { s ->
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                Modifier.size(96.dp).background(Brush.linearGradient(listOf(Accent, Pink, AccentLight)), CircleShape),
                contentAlignment = Alignment.Center
            ) { Text("OP", fontSize = 40.sp, fontWeight = FontWeight.ExtraBold, color = Color.White) }

            if (s in Step.PHONE..Step.CODE && !forgot) Row(
                Modifier.padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                for (i in Step.PHONE.ordinal..Step.CODE.ordinal) Box(
                    Modifier.size(if (i == s.ordinal) 26.dp else 8.dp, 8.dp)
                        .background(if (i <= s.ordinal) Accent else MaterialTheme.colorScheme.outline, CircleShape)
                )
            }

            Column(
                Modifier.padding(top = 18.dp).fillMaxWidth().glass(RoundedCornerShape(32.dp)).padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                when (s) {
                    Step.WELCOME -> {
                        Title("Welcome to One Peice", "Simple, fresh messaging with your friends.")
                        Primary("Create account") { forgot = false; password = ""; go(Step.PHONE) }
                        TextButton(onClick = { forgot = false; password = ""; go(Step.LOGIN_PHONE) }) {
                            Text("I already have an account")
                        }
                        LegalLinks { legal = it }
                    }
                    Step.PHONE -> {
                        Title("Your phone number", "One number can have only one account.")
                        Field(phone, { phone = it }, "01XXXXXXXXX", KeyboardType.Phone)
                        Primary("Continue", !busy && phone.isNotBlank()) { check("phone", phone, Step.NAME) }
                    }
                    Step.NAME -> {
                        Title("What's your name?", "This is how friends will see you.")
                        Field(first, { first = it.take(30) }, "First name")
                        Field(last, { last = it.take(30) }, "Last name")
                        Primary("Continue", first.isNotBlank() && last.isNotBlank()) { go(Step.USERNAME) }
                    }
                    Step.USERNAME -> {
                        Title("Pick a username", "4-20 characters: a-z, 0-9 and _")
                        Field(username, { username = it.lowercase().trim() }, "username", KeyboardType.Ascii)
                        Primary("Continue", !busy && username.isNotBlank()) { check("username", username, Step.EMAIL) }
                    }
                    Step.EMAIL -> {
                        Title("Your Gmail", "We will send a 6-digit code to it.")
                        Field(email, { email = it.trim() }, "name@gmail.com", KeyboardType.Email)
                        Primary("Continue", !busy && email.isNotBlank()) { check("email", email, Step.PASSWORD) }
                    }
                    Step.PASSWORD -> {
                        Title("Create a password", "A new one for One Peice. Never use your Gmail password.")
                        Field(password, { password = it }, "Password (6+ characters)", KeyboardType.Password, true)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(agree, { agree = it })
                            Text("I am 14 or older and agree to the Terms and Privacy Policy.", fontSize = 14.sp)
                        }
                        LegalLinks { legal = it }
                        Primary("Send code", !busy && agree && password.length >= 6) {
                            run { sendCode(); go(Step.CODE) }
                        }
                    }
                    Step.CODE -> {
                        Title("Enter the code", "Sent to $masked. Check Spam too.")
                        CodeBoxes(code, verified, shake.value) {
                            if (!busy) {
                                code = it
                                if (it.length == 6) verify()
                            }
                        }
                        if (verified) Text("✓ Verified", color = Color(0xFF2FD67A), fontSize = 20.sp)
                        TextButton(enabled = resendIn == 0 && !busy, onClick = { run { sendCode() } }) {
                            Text(if (resendIn > 0) "Resend code in ${resendIn}s" else "Resend code")
                        }
                    }
                    Step.LOGIN_PHONE -> {
                        Title("Log in", "Enter your phone number.")
                        Field(phone, { phone = it }, "01XXXXXXXXX", KeyboardType.Phone)
                        Primary("Continue", phone.isNotBlank()) { password = ""; pin = ""; go(Step.LOGIN_PASS) }
                    }
                    Step.LOGIN_PASS -> {
                        Title("Your password", phone)
                        Field(password, { password = it }, "Password", KeyboardType.Password, true)
                        Primary("Log in", !busy && password.isNotEmpty()) { pin = ""; run { login() } }
                        TextButton(onClick = { go(Step.FORGOT_PHONE) }) { Text("Forgot password?") }
                    }
                    Step.PIN -> {
                        Title("2-step verification", "Enter your 6-digit PIN.")
                        Field(pin, { pin = it.filter(Char::isDigit).take(6) }, "PIN", KeyboardType.NumberPassword, true)
                        Primary("Unlock", !busy && pin.length == 6) { run { login() } }
                    }
                    Step.FORGOT_PHONE -> {
                        Title("Reset password", "The code will go to the Gmail on your account.")
                        Field(phone, { phone = it }, "01XXXXXXXXX", KeyboardType.Phone)
                        Primary("Continue", phone.isNotBlank()) { forgot = true; password = ""; go(Step.NEW_PASS) }
                    }
                    Step.NEW_PASS -> {
                        Title("New password", "This also turns off 2-step and backup password.")
                        Field(password, { password = it }, "Password (6+ characters)", KeyboardType.Password, true)
                        Primary("Send code", !busy && password.length >= 6) { run { sendCode(); go(Step.CODE) } }
                    }
                }
                if (busy) CircularProgressIndicator(Modifier.padding(12.dp))
                if (error.isNotEmpty()) Text(
                    error, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 12.dp)
                )
            }
        }
    }
}

@Composable
private fun Title(title: String, sub: String) {
    Text(title, fontSize = 25.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
    Text(
        sub, Modifier.padding(top = 8.dp, bottom = 18.dp), textAlign = TextAlign.Center,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun Field(
    value: String, onChange: (String) -> Unit, label: String,
    type: KeyboardType = KeyboardType.Text, secret: Boolean = false
) {
    OutlinedTextField(
        value, onChange, Modifier.fillMaxWidth().padding(bottom = 12.dp),
        label = { Text(label) }, singleLine = true, shape = RoundedCornerShape(20.dp),
        keyboardOptions = KeyboardOptions(keyboardType = type),
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None
    )
}

@Composable
private fun Primary(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    val press = if (enabled) Modifier.bounce(onClick) else Modifier
    val colors = if (enabled) listOf(Accent, Pink) else listOf(Color.Gray.copy(0.4f), Color.Gray.copy(0.4f))
    Box(
        Modifier.fillMaxWidth().padding(top = 8.dp).then(press)
            .background(Brush.linearGradient(colors), CircleShape).padding(vertical = 16.dp),
        contentAlignment = Alignment.Center
    ) { Text(text, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold) }
}

@Composable
private fun LegalLinks(open: (String) -> Unit) {
    Row {
        TextButton(onClick = { open("terms") }) { Text("Terms") }
        TextButton(onClick = { open("privacy") }) { Text("Privacy Policy") }
    }
}

@Composable
private fun CodeBoxes(code: String, ok: Boolean, shake: Float, onChange: (String) -> Unit) {
    BasicTextField(
        value = code,
        onValueChange = { onChange(it.filter(Char::isDigit).take(6)) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        modifier = Modifier.graphicsLayer { translationX = shake },
        decorationBox = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(6) { i ->
                    val color = when {
                        ok -> Color(0xFF2FD67A)
                        i == code.length -> Accent
                        else -> MaterialTheme.colorScheme.outline
                    }
                    Box(
                        Modifier.size(40.dp, 52.dp).border(2.dp, color, RoundedCornerShape(14.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        AnimatedContent(code.getOrNull(i)?.toString() ?: "", label = "digit") {
                            Text(it, fontSize = 24.sp, color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            }
        }
    )
}
