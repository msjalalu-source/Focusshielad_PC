package com.example.shim

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf

val LocalContext = staticCompositionLocalOf<Context> { Context() }

@Composable
fun stringResource(id: String, vararg args: Any): String =
    if (args.isEmpty()) id else String.format(id, *args)

object ActivityResultContracts {
    class StartActivityForResult
}

class PcLauncher {
    fun launch(input: Any?) {}
}

@Composable
fun rememberLauncherForActivityResult(
    contract: ActivityResultContracts.StartActivityForResult,
    onResult: (Any?) -> Unit
): PcLauncher = remember { PcLauncher() }
