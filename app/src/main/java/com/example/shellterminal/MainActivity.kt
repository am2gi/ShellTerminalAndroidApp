package com.example.shellterminal

import android.content.Context
import android.os.Bundle
import android.os.Process as AndroidProcess
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    ShellTerminalScreen()
                }
            }
        }
    }
}

@Composable
fun ShellTerminalScreen() {
    val context = LocalContext.current
    var output by remember { mutableStateOf("") }
    var command by remember { mutableStateOf("") }
    var ctrlPressed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()
    val shell = remember { ShellSession() }

    val startSession: () -> Unit = {
        shell.start(context, scope) { newOutput ->
            output = (output + newOutput).takeLast(20000)
        }
    }

    DisposableEffect(Unit) {
        startSession()
        onDispose {
            shell.stop()
        }
    }

    LaunchedEffect(output) {
        scrollState.scrollTo(scrollState.maxValue)
    }

    val sendCtrlC: () -> Unit = {
        output += "^C\n"
        scope.launch(Dispatchers.IO) {
            shell.sendInterrupt()
        }
    }

    val sendCommand: () -> Unit = {
        val raw = command
        command = ""
        if (ctrlPressed && raw.length == 1) {
            ctrlPressed = false
            val ch = raw.uppercase()[0]
            if (ch == 'C') {
                sendCtrlC()
            } else if (ch in 'A'..'Z') {
                val ctrlChar = (ch.code - 64).toChar()
                output += "^$ch\n"
                scope.launch(Dispatchers.IO) {
                    shell.write(ctrlChar.toString())
                }
            }
        } else {
            output += "$ $raw\n"
            scope.launch(Dispatchers.IO) {
                shell.write(raw + "\n")
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .padding(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "UID: ${AndroidProcess.myUid()} | /system/bin/sh",
                style = MaterialTheme.typography.labelSmall
            )
            TextButton(
                onClick = {
                    output = "[Сессия перезапущена]\n"
                    shell.stop()
                    startSession()
                },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
            ) {
                Text("Restart", style = MaterialTheme.typography.labelSmall)
            }
        }

        Text(
            text = output.ifEmpty { "Готово. Введите любую команду.\n" },
            fontFamily = FontFamily.Monospace,
            modifier = Modifier
                .weight(1f)
                .verticalScroll(scrollState)
                .fillMaxWidth(),
            style = MaterialTheme.typography.bodySmall
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilledTonalButton(
                onClick = sendCtrlC,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Text("Ctrl+C", style = MaterialTheme.typography.labelMedium)
            }

            if (ctrlPressed) {
                Button(
                    onClick = { ctrlPressed = false },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Text("CTRL (ON)", style = MaterialTheme.typography.labelMedium)
                }
            } else {
                OutlinedButton(
                    onClick = { ctrlPressed = true },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Text("CTRL", style = MaterialTheme.typography.labelMedium)
                }
            }

            OutlinedButton(
                onClick = { output = "" },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Text("Clear", style = MaterialTheme.typography.labelMedium)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = command,
                onValueChange = { newValue ->
                    if (ctrlPressed && newValue.length == 1) {
                        ctrlPressed = false
                        val ch = newValue.uppercase()[0]
                        if (ch == 'C') {
                            sendCtrlC()
                        } else if (ch in 'A'..'Z') {
                            val ctrlChar = (ch.code - 64).toChar()
                            output += "^$ch\n"
                            scope.launch(Dispatchers.IO) {
                                shell.write(ctrlChar.toString())
                            }
                        }
                        command = ""
                    } else {
                        command = newValue
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown &&
                            event.isCtrlPressed &&
                            event.key == Key.C
                        ) {
                            sendCtrlC()
                            true
                        } else {
                            false
                        }
                    },
                singleLine = true,
                placeholder = { Text(if (ctrlPressed) "Нажмите букву (например C)..." else "$ ") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { sendCommand() })
            )
            Spacer(Modifier.width(8.dp))
            Button(onClick = sendCommand) {
                Text("▶")
            }
        }
    }
}

class ShellSession {
    private var process: Process? = null
    private var writer: OutputStreamWriter? = null
    private var readJob: Job? = null
    private var shellPid: Long? = null

    fun start(context: Context, scope: CoroutineScope, onOutput: (String) -> Unit) {
        readJob = scope.launch(Dispatchers.IO) {
            try {
                val pb = ProcessBuilder("/system/bin/sh")
                pb.redirectErrorStream(true)
                pb.directory(context.filesDir)

                val proc = pb.start()
                process = proc
                writer = OutputStreamWriter(proc.outputStream)
                shellPid = getPid(proc)

                val reader = BufferedReader(InputStreamReader(proc.inputStream))
                var line: String? = null
                while (isActive && reader.readLine().also { line = it } != null) {
                    val text = (line ?: "") + "\n"
                    withContext(Dispatchers.Main) {
                        onOutput(text)
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    onOutput("\n[Ошибка: ${e.message}]\n")
                }
            }
        }
    }

    fun write(cmd: String) {
        try {
            writer?.write(cmd)
            writer?.flush()
        } catch (_: Exception) {
        }
    }

    fun sendInterrupt() {
        try {
            writer?.write("\u0003")
            writer?.flush()

            val pid = shellPid
            if (pid != null) {
                Runtime.getRuntime().exec(arrayOf("/system/bin/sh", "-c", "pkill -INT -P $pid")).waitFor()
            }
        } catch (_: Exception) {
        }
    }

    fun stop() {
        readJob?.cancel()
        try {
            val pid = shellPid
            if (pid != null) {
                Runtime.getRuntime().exec(arrayOf("/system/bin/sh", "-c", "pkill -9 -P $pid"))
            }
            writer?.close()
            process?.destroy()
        } catch (_: Exception) {
        }
    }

    private fun getPid(proc: Process): Long? {
        return try {
            val field = proc.javaClass.getDeclaredField("pid")
            field.isAccessible = true
            (field.get(proc) as? Number)?.toLong()
        } catch (_: Exception) {
            null
        }
    }
}
