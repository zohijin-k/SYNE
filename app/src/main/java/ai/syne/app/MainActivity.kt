package ai.syne.app

import ai.syne.app.ui.DebugScreen
import ai.syne.app.ui.DebugViewModel
import ai.syne.app.ui.SyneTheme
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat

class MainActivity : ComponentActivity() {

    private val vm: DebugViewModel by viewModels()

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
            SyneLog.i("permissions: $result")
            vm.startSignals() // 거부돼도 시작: 해당 채널은 FAILED → AUTO면 Replay로 전환
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            SyneTheme { DebugScreen(vm) }
        }

        val missing = RUNTIME_PERMISSIONS.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty() || savedInstanceState != null) {
            vm.startSignals()
        } else {
            permissionLauncher.launch(missing.toTypedArray())
        }
    }

    private companion object {
        /** 매니페스트 선언 중 런타임 승인이 필요할 수 있는 것들. 기기에 정의되지 않은 권한은 자동 거부된다. */
        val RUNTIME_PERMISSIONS = listOfNotNull(
            "android.car.permission.CAR_SPEED", // 거부 시 SPEED 채널 FAILED
            "android.car.permission.CAR_POWERTRAIN",
            "pleos.car.permission.CAR_DRIVE",
            "pleos.car.permission.CAR_LIGHTS",
            "pleos.car.permission.NAVI_ROUTE",
            "pleos.car.permission.NAVI_ROUTE_SEARCH",
            if (Build.VERSION.SDK_INT >= 33) Manifest.permission.POST_NOTIFICATIONS else null, // 재생 알림
        )
    }
}
