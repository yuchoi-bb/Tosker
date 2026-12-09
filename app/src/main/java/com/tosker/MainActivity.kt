package com.tosker

import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.provider.Settings
import android.speech.RecognizerIntent
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInClient
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.auth.api.signin.GoogleSignInStatusCodes
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import com.google.api.services.calendar.CalendarScopes
import com.google.api.services.drive.DriveScopes
import com.google.api.services.tasks.TasksScopes
import com.tosker.reminder.HabitReminder
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.tosker.strava.GymGeofence
import com.tosker.strava.StravaClient
import com.tosker.ui.ToskerApp
import com.tosker.update.UpdateInfo
import com.tosker.viewmodel.ToskerViewModel
import java.io.File

class MainActivity : ComponentActivity() {

    private val viewModel: ToskerViewModel by viewModels()
    private lateinit var googleSignInClient: GoogleSignInClient

    private var downloadId: Long = -1L
    private var pendingApkFile: File? = null

    private val signInLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val task = GoogleSignIn.getSignedInAccountFromIntent(result.data)
        try {
            val account = task.getResult(ApiException::class.java)
            viewModel.onSignInSuccess(account, this)
        } catch (e: ApiException) {
            viewModel.onSignInFailure(buildSignInErrorMessage(e.statusCode, result.resultCode))
        } catch (e: Exception) {
            viewModel.onSignInFailure("알 수 없는 오류: ${e.message} (resultCode=${result.resultCode})")
        }
    }

    private val voiceLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            val matches = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            matches?.firstOrNull()?.let { viewModel.appendVoiceText(it) }
        }
    }

    private fun startVoiceInput() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ko-KR")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "ko-KR")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "말씀하세요...")
        }
        try {
            voiceLauncher.launch(intent)
        } catch (e: Exception) {
            viewModel.onVoiceError("음성 인식을 지원하지 않는 기기입니다.")
        }
    }

    private var pendingCameraUri: Uri? = null

    private val documentPickerLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val cameraUri = pendingCameraUri
        pendingCameraUri = null
        if (result.resultCode == RESULT_OK) {
            val uri = result.data?.data ?: cameraUri
            if (uri != null) handlePickedDocumentImage(uri)
            else viewModel.onDocumentPickError("이미지를 가져오지 못했습니다.")
        }
    }

    /** 갤러리에서 고르거나 카메라로 바로 찍을 수 있는 시스템 선택 창을 띄운다. */
    private fun launchDocumentPicker() {
        val galleryIntent = Intent(Intent.ACTION_GET_CONTENT).apply { type = "image/*" }

        val photoFile = File(cacheDir, "scan_${System.currentTimeMillis()}.jpg")
        val photoUri = FileProvider.getUriForFile(this, "$packageName.fileprovider", photoFile)
        pendingCameraUri = photoUri
        val cameraIntent = Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
            putExtra(MediaStore.EXTRA_OUTPUT, photoUri)
            addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }

        val chooser = Intent.createChooser(galleryIntent, "문서 사진 선택").apply {
            putExtra(Intent.EXTRA_INITIAL_INTENTS, arrayOf(cameraIntent))
        }
        try {
            documentPickerLauncher.launch(chooser)
        } catch (e: Exception) {
            viewModel.onDocumentPickError("사진 선택을 열지 못했습니다: ${e.message}")
        }
    }

    private fun handlePickedDocumentImage(uri: Uri) {
        try {
            val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: throw IllegalStateException("이미지를 읽을 수 없습니다.")
            val mimeType = contentResolver.getType(uri) ?: "image/jpeg"
            viewModel.analyzeDocument(bytes, mimeType)
        } catch (e: Exception) {
            viewModel.onDocumentPickError("이미지를 불러오지 못했습니다: ${e.message}")
        }
    }

    // 다운로드 완료 시 패키지 설치 화면을 띄우는 리시버
    private val downloadReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val id = intent?.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L) ?: -1L
            if (id == downloadId && id != -1L) {
                pendingApkFile?.let { installApk(it) }
            }
        }
    }

    /** GitHub 릴리즈 APK를 DownloadManager로 내려받고 완료 시 설치 화면을 띄움 */
    private fun downloadAndInstall(info: UpdateInfo) {
        try {
            val dir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            val file = File(dir, info.apkName)
            if (file.exists()) file.delete()
            pendingApkFile = file

            val request = DownloadManager.Request(Uri.parse(info.apkUrl)).apply {
                setTitle("Tosker ${info.tagName}")
                setDescription("업데이트 다운로드 중...")
                setNotificationVisibility(
                    DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED
                )
                setDestinationInExternalFilesDir(
                    this@MainActivity,
                    Environment.DIRECTORY_DOWNLOADS,
                    info.apkName
                )
                setMimeType("application/vnd.android.package-archive")
            }
            val dm = getSystemService(DOWNLOAD_SERVICE) as DownloadManager
            downloadId = dm.enqueue(request)
            Toast.makeText(this, "업데이트 다운로드를 시작합니다...", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, "다운로드 실패: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    /** 다운로드한 APK 파일에 대해 패키지 설치 인텐트 실행 */
    private fun installApk(file: File) {
        try {
            val uri = FileProvider.getUriForFile(
                this, "$packageName.fileprovider", file
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(this, "설치 실행 실패: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    /** Google Sign-In 상태 코드를 사람이 읽을 수 있는 진단 메시지로 변환 */
    private fun buildSignInErrorMessage(statusCode: Int, resultCode: Int): String {
        val codeName = GoogleSignInStatusCodes.getStatusCodeString(statusCode)
        val hint = when (statusCode) {
            CommonStatusCodes.DEVELOPER_ERROR ->
                "앱의 SHA-1/패키지명이 Google Cloud OAuth 클라이언트에 등록되지 않았거나 불일치합니다.\n" +
                "SHA-1: DF:76:1B:99:2A:BB:C9:CE:79:61:72:71:99:47:8F:83:62:BA:59:39\n" +
                "패키지명: com.tosker"
            GoogleSignInStatusCodes.SIGN_IN_CANCELLED ->
                "사용자가 로그인을 취소했습니다."
            GoogleSignInStatusCodes.SIGN_IN_FAILED ->
                "로그인 실패. OAuth 동의 화면/테스트 사용자 설정 또는 Tasks API 활성화를 확인하세요."
            CommonStatusCodes.NETWORK_ERROR ->
                "네트워크 오류. 연결 상태를 확인하세요."
            CommonStatusCodes.INTERNAL_ERROR ->
                "Google Play 서비스 내부 오류. 잠시 후 다시 시도하세요."
            CommonStatusCodes.API_NOT_CONNECTED ->
                "Google Play 서비스 연결 실패. 기기의 Play 서비스 상태를 확인하세요."
            else ->
                "상세 진단이 필요합니다."
        }
        return "code $statusCode ($codeName) / resultCode=$resultCode\n$hint"
    }

    /**
     * 잠금화면 위에 앱 창을 띄우고 꺼진 화면을 켭니다.
     * API 27+ 는 전용 API를, 그 이전 버전은 윈도우 플래그를 사용합니다.
     */
    private fun enableShowWhenLocked() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                        WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* 거부해도 앱은 그대로 동작한다 */ }

    /** 저녁 알림을 위해 알림 권한을 확인하고, 알람을 예약한다. */
    private fun setUpReminder() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
                    PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        HabitReminder.apply(this)
    }

    /** Strava 로그인 후 브라우저가 돌려준 code 를 받아 연결을 마친다. */
    private fun handleStravaRedirect(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme != "http" || data.host != "localhost") return
        val code = data.getQueryParameter("code")
        if (!code.isNullOrBlank()) viewModel.completeStravaAuth(code)
    }

    private val locationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { granted ->
        if (granted[Manifest.permission.ACCESS_FINE_LOCATION] == true) {
            captureCurrentPlace()
        } else {
            Toast.makeText(this, "위치 권한이 필요합니다.", Toast.LENGTH_LONG).show()
        }
    }

    /** 지금 있는 자리를 헬스장 기준점으로 저장한다. */
    private fun saveCurrentPlaceAsGym() {
        if (!GymGeofence.hasLocationPermission(this)) {
            locationPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
            return
        }
        captureCurrentPlace()
    }

    @SuppressLint("MissingPermission")
    private fun captureCurrentPlace() {
        Toast.makeText(this, "위치를 확인하는 중...", Toast.LENGTH_SHORT).show()
        val client = LocationServices.getFusedLocationProviderClient(this)
        client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
            .addOnSuccessListener { loc ->
                if (loc == null) {
                    Toast.makeText(this, "위치를 가져오지 못했습니다. 밖에서 다시 시도하세요.", Toast.LENGTH_LONG).show()
                } else {
                    viewModel.saveStravaPlace(loc.latitude, loc.longitude)
                    askBackgroundLocationIfNeeded()
                }
            }
            .addOnFailureListener {
                Toast.makeText(this, "위치 확인 실패: ${it.message}", Toast.LENGTH_LONG).show()
            }
    }

    /** 앱을 닫아도 감지하려면 "항상 허용"이 필요하다. 설정 화면으로 안내한다. */
    private fun askBackgroundLocationIfNeeded() {
        if (GymGeofence.hasBackgroundPermission(this)) return
        Toast.makeText(
            this,
            "앱을 닫아도 감지하려면 위치 권한을 \"항상 허용\"으로 바꿔주세요.",
            Toast.LENGTH_LONG
        ).show()
        runCatching {
            startActivity(
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", packageName, null)
                )
            )
        }
    }

    /** Strava 로그인 페이지를 브라우저로 연다. */
    private fun openStravaLogin() {
        val clientId = viewModel.stravaClientId()
        if (clientId.isBlank() || !clientId.all(Char::isDigit)) {
            Toast.makeText(
                this,
                "Client ID(숫자)를 먼저 저장하세요. strava.com/settings/api 에서 확인할 수 있습니다.",
                Toast.LENGTH_LONG
            ).show()
            return
        }
        runCatching {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(StravaClient.authorizeUrl(clientId))))
        }.onFailure {
            Toast.makeText(this, "브라우저를 열 수 없습니다.", Toast.LENGTH_LONG).show()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleStravaRedirect(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // 잠금화면 위에 표시 + 꺼진 화면 켜기 (빠른설정 타일/알림에서 바로 실행 가능)
        enableShowWhenLocked()

        setUpReminder()

        // 다운로드 완료 브로드캐스트 등록
        ContextCompat.registerReceiver(
            this,
            downloadReceiver,
            IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE),
            ContextCompat.RECEIVER_EXPORTED
        )

        // 앱 시작 시 GitHub 최신 릴리즈와 현재 버전 비교 → 더 높으면 업데이트 버튼 노출
        viewModel.checkForUpdate(BuildConfig.VERSION_NAME)

        val tasksScope = Scope(TasksScopes.TASKS)
        val calendarScope = Scope(CalendarScopes.CALENDAR_EVENTS)
        // 어떤 캘린더가 있는지(G개인, 가족 등) 읽으려면 따로 필요하다.
        val calendarListScope = Scope(CalendarScopes.CALENDAR_READONLY)
        // 설정을 기기 간 동기화하기 위한 Drive 앱 전용 폴더 접근 권한
        val driveAppDataScope = Scope(DriveScopes.DRIVE_APPDATA)

        val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestEmail()
            .requestScopes(tasksScope, calendarScope, calendarListScope, driveAppDataScope)
            .build()

        googleSignInClient = GoogleSignIn.getClient(this, gso)

        val lastAccount = GoogleSignIn.getLastSignedInAccount(this)
        if (lastAccount != null &&
            GoogleSignIn.hasPermissions(lastAccount, tasksScope, calendarScope, driveAppDataScope)
        ) {
            viewModel.onSignInSuccess(lastAccount, this)
        } else {
            viewModel.setLoggedOut()
        }

        viewModel.refreshStravaConnected()
        GymGeofence.register(this)
        handleStravaRedirect(intent)

        setContent {
            ToskerApp(
                viewModel = viewModel,
                onSignInClick = {
                    signInLauncher.launch(googleSignInClient.signInIntent)
                },
                onSignOutClick = {
                    googleSignInClient.signOut().addOnCompleteListener {
                        viewModel.setLoggedOut()
                    }
                },
                onStartVoice = ::startVoiceInput,
                onStravaLogin = ::openStravaLogin,
                onSaveGymPlace = ::saveCurrentPlaceAsGym,
                onScanDocument = ::launchDocumentPicker,
                onUpdateClick = { info -> downloadAndInstall(info) },
                onDismiss = { finish() }
            )
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        runCatching { unregisterReceiver(downloadReceiver) }
    }
}
