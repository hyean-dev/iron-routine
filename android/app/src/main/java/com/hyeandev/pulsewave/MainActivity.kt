package com.hyeandev.pulsewave

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.content.ContextCompat
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.hyeandev.pulsewave.health.HealthWriter
import com.hyeandev.pulsewave.hr.HeartRateMonitor
import com.hyeandev.pulsewave.model.AppState
import com.hyeandev.pulsewave.ui.AppViewModel
import com.hyeandev.pulsewave.ui.HistoryScreen
import com.hyeandev.pulsewave.ui.HomeScreen
import com.hyeandev.pulsewave.ui.IronTheme
import com.hyeandev.pulsewave.ui.Palette
import com.hyeandev.pulsewave.ui.ResultScreen
import com.hyeandev.pulsewave.ui.ReviewScreen
import com.hyeandev.pulsewave.ui.SessionScreen
import com.hyeandev.pulsewave.ui.SettingsScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            IronTheme {
                Surface(Modifier.fillMaxSize(), color = Palette.Bg) {
                    App(viewModel())
                }
            }
        }
    }
}

private fun btPermissions(): Array<String> =
    if (Build.VERSION.SDK_INT >= 31) arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
    else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)

private fun hasBtPermissions(ctx: Context) = btPermissions().all {
    ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED
}

private fun openUrl(ctx: Context, url: String) {
    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
}

@Composable
fun App(vm: AppViewModel) {
    val st by vm.state.collectAsStateWithLifecycle()
    val hr by vm.hr.state.collectAsStateWithLifecycle()
    val now by vm.now.collectAsStateWithLifecycle()
    val result by vm.result.collectAsStateWithLifecycle()
    val healthOk by vm.healthOk.collectAsStateWithLifecycle()
    val week by vm.weekMinutes.collectAsStateWithLifecycle()
    val msg by vm.message.collectAsStateWithLifecycle()
    val update by vm.update.collectAsStateWithLifecycle()
    val ctx = LocalContext.current

    LaunchedEffect(msg) {
        msg?.let {
            Toast.makeText(ctx, it, Toast.LENGTH_SHORT).show()
            vm.clearMessage()
        }
    }

    val view = LocalView.current
    val active = st.draft != null
    DisposableEffect(active) {
        view.keepScreenOn = active
        onDispose { view.keepScreenOn = false }
    }

    var pendingScan by rememberSaveable { mutableIntStateOf(0) }
    val btLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        if (res.values.all { it }) {
            if (pendingScan == 1) vm.scanHr() else vm.connectHr()
        } else {
            vm.toast("심박계를 쓰려면 근처 기기(블루투스) 권한이 필요해")
        }
    }
    val connectHr: () -> Unit = {
        pendingScan = 0
        if (hasBtPermissions(ctx)) vm.connectHr() else btLauncher.launch(btPermissions())
    }
    val scanHr: () -> Unit = {
        pendingScan = 1
        if (hasBtPermissions(ctx)) vm.scanHr() else btLauncher.launch(btPermissions())
    }

    val hcLauncher = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) {
        vm.refreshHealth()
    }
    val requestHealth: () -> Unit = {
        when (vm.health.sdkStatus()) {
            HealthConnectClient.SDK_AVAILABLE -> hcLauncher.launch(vm.health.permissions)
            HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED ->
                openUrl(ctx, "market://details?id=${HealthWriter.PROVIDER_PACKAGE}&url=healthconnect%3A%2F%2Fonboarding")
            else -> vm.toast("이 기기에서는 헬스 커넥트를 쓸 수 없어")
        }
    }

    update?.let { rel ->
        AlertDialog(
            onDismissRequest = { vm.dismissUpdate() },
            title = { Text("새 버전 ${rel.name}") },
            text = { Text("받은 APK 파일을 열어 설치하면 기록은 그대로 유지돼.") },
            confirmButton = { TextButton(onClick = { openUrl(ctx, rel.apkUrl ?: rel.pageUrl); vm.dismissUpdate() }) { Text("받기") } },
            dismissButton = { TextButton(onClick = { vm.dismissUpdate() }) { Text("나중에") } },
        )
    }

    val draft = st.draft
    val res = result
    when {
        res != null -> {
            BackHandler { vm.dismissResult() }
            ResultScreen(res, st) { vm.dismissResult() }
        }
        draft != null && draft.finishedMs != null -> ReviewScreen(
            draft = draft,
            suggestion = vm::lastRepsFor,
            onRep = vm::setRep,
            onSave = vm::saveSession,
            onResume = vm::resumeTimer,
            onDiscard = vm::discardSession,
        )
        draft != null -> SessionScreen(
            draft = draft,
            now = now,
            hr = hr,
            hrMax = vm.hrMax(),
            suggestion = vm::lastRepsFor,
            onRep = vm::setRep,
            onPause = vm::togglePause,
            onSkip = vm::skipSegment,
            onFinish = vm::finishTimer,
            onConnectHr = connectHr,
        )
        else -> MainTabs(vm, st, hr, healthOk, week, update != null, connectHr, scanHr, requestHealth)
    }
}

@Composable
private fun MainTabs(
    vm: AppViewModel,
    st: AppState,
    hr: HeartRateMonitor.State,
    healthOk: Boolean,
    week: Pair<Int, Boolean>,
    hasUpdate: Boolean,
    connectHr: () -> Unit,
    scanHr: () -> Unit,
    requestHealth: () -> Unit,
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(tab) { if (tab == 0) vm.refreshWeek() }
    val itemColors = NavigationBarItemDefaults.colors(
        selectedIconColor = Palette.Kb,
        selectedTextColor = Palette.Kb,
        indicatorColor = Palette.Line,
        unselectedIconColor = Palette.Dim,
        unselectedTextColor = Palette.Dim,
    )
    Scaffold(
        containerColor = Palette.Bg,
        bottomBar = {
            NavigationBar(containerColor = Palette.Panel) {
                NavigationBarItem(tab == 0, { tab = 0 }, { Icon(Icons.Filled.Home, null) }, label = { Text("오늘") }, colors = itemColors)
                @Suppress("DEPRECATION")
                NavigationBarItem(tab == 1, { tab = 1 }, { Icon(Icons.Filled.List, null) }, label = { Text("기록") }, colors = itemColors)
                NavigationBarItem(tab == 2, { tab = 2 }, { Icon(Icons.Filled.Settings, null) }, label = { Text("설정") }, colors = itemColors)
            }
        },
    ) { padding ->
        when (tab) {
            0 -> HomeScreen(
                st = st, hr = hr, healthOk = healthOk, week = week, hasUpdate = hasUpdate,
                onStart = vm::startSession,
                onWeight = vm::changeWeight,
                onConnectHr = connectHr,
                onDisconnectHr = vm::disconnectHr,
                onHealth = requestHealth,
                onUpdate = vm::checkUpdate,
                padding = padding,
            )
            1 -> HistoryScreen(st, healthOk, onResync = { vm.sync(it) }, onDelete = vm::deleteSession, padding = padding)
            else -> SettingsScreen(
                st = st, hr = hr, healthOk = healthOk,
                onLevel = vm::changeLevel,
                onWeight = vm::changeWeight,
                onSettings = { f -> vm.updateSettings(f) },
                onScanHr = scanHr,
                onForgetHr = vm::forgetHr,
                onHealth = requestHealth,
                onCheckUpdate = vm::checkUpdate,
                padding = padding,
            )
        }
    }
}
