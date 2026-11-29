package com.hyeandev.ironroutine

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hyeandev.ironroutine.ui.IronTheme
import com.hyeandev.ironroutine.ui.Palette

/** 헬스 커넥트 권한 화면에서 여는 "개인정보 처리 안내" (헬스 커넥트 필수 요건) */
class PrivacyActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            IronTheme {
                Surface(Modifier.fillMaxSize(), color = Palette.Bg) {
                    Column(Modifier.safeDrawingPadding().padding(24.dp)) {
                        Text("Iron Routine 개인정보 안내", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(16.dp))
                        Text(
                            "Iron Routine은 케틀벨 운동 기록을 위해 헬스 커넥트에 운동 세션, 심박수, 추정 활동 칼로리를 쓰기만 합니다. " +
                                "헬스 커넥트의 다른 데이터는 읽지 않습니다.\n\n" +
                                "운동 기록과 심박 데이터는 이 휴대폰 안에만 저장되며 외부 서버로 보내지 않습니다. " +
                                "앱은 업데이트 확인을 위해 깃허브에 최신 버전 번호만 조회합니다.",
                            color = Palette.Chalk,
                        )
                        Spacer(Modifier.height(24.dp))
                        TextButton(onClick = { finish() }) { Text("닫기") }
                    }
                }
            }
        }
    }
}
