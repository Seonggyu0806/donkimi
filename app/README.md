# 📱 돈킴이 안드로이드 앱

돈킴이의 모바일 앱입니다. React Native(Expo SDK 54, expo-router)로 만들었고, 통화 자동 차단은 Kotlin 네이티브 모듈(CallScreeningService)로 동작합니다.
서버는 배포된 백엔드(`https://donkimi-backend.onrender.com/api/v1`)에 바로 붙습니다.

## 설치 (사용자)

1. 폰에서 [최신 릴리스](https://github.com/Seonggyu0806/donkimi/releases/latest)를 열어 `donkimi-v*.apk`를 받습니다.
2. 파일을 열고 「출처를 알 수 없는 앱 설치」를 허용한 뒤 설치합니다. 이전 버전이 깔려 있으면 업데이트로 설치됩니다.
3. 통화 차단을 쓰려면 앱이 요청할 때 뜨는 시스템 팝업에서 돈킴이를 「통화 스크리닝 앱」으로 지정합니다.
   연락처에 저장된 번호는 안드로이드 정책상 차단 대상에서 빠집니다.

플레이스토어에는 없습니다. APK는 저장소의 `debug.keystore`로 서명되어 있어서 구글 로그인(SHA-1)이 그대로 동작하지만, 이 상태로는 플레이스토어에 올릴 수 없습니다.

## 릴리스 (APK 자동 빌드)

`v*` 태그를 푸시하면 GitHub Actions(`.github/workflows/android-release.yml`)가 APK를 빌드해 같은 이름의 Release에 붙입니다. 빌드는 10~15분 걸립니다.

1. 버전 올리기: `app.json`·`package.json`의 `version`, `android/app/build.gradle`의 `versionCode`(1씩 증가)·`versionName`
2. 커밋·푸시 후 태그 푸시

```
git tag v1.2.0
git push origin v1.2.0
```

## 직접 빌드 (개발자)

준비물: Node.js 20+, JDK 17, Android Studio(SDK) + `ANDROID_HOME`, 폰 USB 디버깅

```
cd app
npm install
cd android
gradlew.bat assembleRelease
adb install -r app\build\outputs\apk\release\app-release.apk
```

- 결과 파일: `android/app/build/outputs/apk/release/app-release.apk` (JS가 내장되어 PC 없이 폰에서 혼자 동작)
- Windows에서 `npx expo run:android`가 `-classpath requires class path specification` 오류로 실패한 적이 있어 `gradlew`를 직접 실행합니다.

개발 중에는 `npx expo start`로 띄우고, USB를 다시 꽂으면 `adb reverse tcp:8081 tcp:8081`을 다시 실행합니다.

## 구조

```
app/
├── src/
│   ├── app/       # expo-router 화면 (홈·진단·마이페이지 탭, url·image·voice·phone 진단, chat, 이력, 차단 목록, 탈퇴 ...)
│   ├── api/       # 백엔드 연동 (client.ts에 서버 주소·토큰 처리)
│   ├── native/    # 네이티브 모듈 래퍼 (통화 차단, 구글 로그인)
│   └── ui/        # 공용 UI (알림창, RichText ...)
└── android/       # 네이티브 안드로이드 프로젝트 (Kotlin 통화 스크리닝)
```

## 버전 기록

| 버전 | 날짜 | 내용 |
|------|------|------|
| v1.2.0 | 2026-12-10 | 새 로고(파랑 방패 + ₩)로 앱 아이콘·스플래시 교체, 안 쓰는 템플릿 이미지 정리 |
| v1.1.0 | 2026-12-01 | 진단 후 챗봇에 진단 결과를 함께 보내 맥락을 알고 답함, URL 진단 요약에 주소·AI 설명 포함 |
| v1.0.0 | 2026-11-26 | 첫 Release (GitHub Actions 자동 빌드) |
