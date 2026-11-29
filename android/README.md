# Iron Routine (Android)

케틀벨 하나로 하는 주 3회 A/B 5×5 루틴 기록 앱.

- 세트별 횟수 기록(StrongLifts 방식 동그라미), 휴식 타이머(진동·소리)
- 이중 진행: 전 세트 성공 → 횟수 +1(스윙 +2) → 최대 횟수 넘으면 무게 +2kg, 3번 연속 미달 → 목표 낮춤
- 조절식 케틀벨(껍데기 12kg + 추 2kg×3·3kg×2·4kg×2) 무게별 추 조합 안내
- 폴라 H10 심박(표준 BLE 심박 서비스)
- 헬스 커넥트에 운동 세션·심박·추정 활동 칼로리 기록 → 삼성헬스·구글 헬스로 전달

## 설치
[Releases](https://github.com/hyean-dev/iron-routine/releases/latest)에서 최신 `IronRoutine-*.apk`를 받아 설치.
`android/` 아래가 바뀌어 main에 올라가면 GitHub Actions가 새 APK를 자동으로 릴리스한다.

서명 키(`keystore/release.jks`)는 업데이트 덮어쓰기용으로 저장소에 고정 보관한다.
