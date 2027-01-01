package com.moa.terminal.ui

import androidx.compose.runtime.staticCompositionLocalOf
import com.moa.terminal.data.AppLanguage
import com.moa.terminal.data.resolveAppLanguage

class AppStrings {
    var isKorean: Boolean = false
    lateinit var cancel: String
    lateinit var save: String
    lateinit var delete: String
    lateinit var edit: String
    lateinit var close: String
    lateinit var open: String
    lateinit var retry: String
    lateinit var change: String
    lateinit var create: String
    lateinit var execute: String
    lateinit var saving: String
    lateinit var saved: String
    lateinit var notifChannelName: String
    lateinit var notifChannelDesc: String
    lateinit var notifTitle: String
    lateinit var notifText: (sshCount: Int, sftpCount: Int) -> String
    lateinit var agentChannelName: String
    lateinit var agentChannelDesc: String
    lateinit var agentTitlePermissionRequest: String
    lateinit var agentTitleNotification: String
    lateinit var agentTitlePreCompact: String
    lateinit var agentTitleStop: String
    lateinit var agentTitleBlocked: String
    lateinit var agentTitleDone: String
    lateinit var agentTitleError: String
    lateinit var agentReasonPermission: String
    lateinit var agentReasonQuestion: String
    lateinit var agentReasonAuth: String
    lateinit var agentReasonBlocked: String
    lateinit var agentReasonDone: String
    lateinit var agentReasonError: String
    lateinit var workspaceHomeCd: String
    lateinit var addTabTitle: String
    lateinit var addTabSubtitle: String
    lateinit var addTabCloseCd: String
    lateinit var newTerminalTab: String
    lateinit var noHostsAddTabHint: String
    lateinit var openSftpTab: String
    lateinit var openSftpTabSubtitle: String
    lateinit var openSnippetsHosts: String
    lateinit var trashCd: String
    lateinit var trashReleaseToClose: String
    lateinit var trashDropToClose: String
    lateinit var trashHintRelease: String
    lateinit var trashHintReorder: String
    lateinit var tabRenameTarget: String
    lateinit var tabRenameRelease: String
    lateinit var tabRenameHintRelease: String
    lateinit var tabRenameDialogTitle: String
    lateinit var tabRenameDialogDesc: String
    lateinit var tabRenamePlaceholder: String
    lateinit var snippetsTitle: String
    lateinit var snippetsSubtitle: String
    lateinit var addSnippet: String
    lateinit var snippetMenuCd: String
    lateinit var snippetTerminalsSummary: (Int) -> String
    lateinit var deletedHost: String
    lateinit var moreTerminals: (Int) -> String
    lateinit var launchAllHint: String
    lateinit var newSnippetTitle: String
    lateinit var editSnippetTitle: String
    lateinit var snippetEditorSubtitle: String
    lateinit var snippetNameLabel: String
    lateinit var snippetNamePlaceholder: String
    lateinit var addTerminal: String
    lateinit var terminalIndex: (Int) -> String
    lateinit var removeTerminalCd: String
    lateinit var hostLabel: String
    lateinit var selectHost: String
    lateinit var hostListCd: String
    lateinit var tabTitleOptional: String
    lateinit var tabTitlePlaceholder: String
    lateinit var startCommandOptional: String
    lateinit var startCommandHint: String
    lateinit var terminalCountLabel: (Int) -> String
    lateinit var errSnippetNameRequired: String
    lateinit var errSnippetItemRequired: String
    lateinit var errSnippetInvalidHost: String
    lateinit var deleteSnippetTitle: String
    lateinit var deleteSnippetMsg: (String) -> String
    lateinit var msgRegisterHostFirst: String
    lateinit var msgSnippetSaved: (String) -> String
    lateinit var msgSnippetUpdated: (String) -> String
    lateinit var msgSnippetDeleted: (String) -> String
    lateinit var msgSnippetEmpty: String
    lateinit var msgSnippetSkippedHosts: (Int) -> String
    lateinit var msgNoLaunchableTerminal: String
    lateinit var hostsTitle: String
    lateinit var hostsSubtitle: String
    lateinit var addHost: String
    lateinit var editHostTitle: String
    lateinit var hostEditorSubtitle: String
    lateinit var hostIpOrDomain: String
    lateinit var hostIpPlaceholder: String
    lateinit var usernameLabel: String
    lateinit var usernamePlaceholder: String
    lateinit var portLabel: String
    lateinit var passwordLabel: String
    lateinit var hidePasswordCd: String
    lateinit var showPasswordCd: String
    lateinit var hostKeyPinnedLabel: String
    lateinit var resetKey: String
    lateinit var deleteHostButton: String
    lateinit var editHostCd: String
    lateinit var deleteHostCd: String
    lateinit var deleteHostTitle: String
    lateinit var deleteHostMsg: (String) -> String
    lateinit var errHostRequired: String
    lateinit var errHostWhitespace: String
    lateinit var errUsernameRequired: String
    lateinit var errPortRange: String
    lateinit var msgHostAdded: String
    lateinit var msgHostSaved: String
    lateinit var msgHostDeleted: (String) -> String
    lateinit var msgHostAddressChangedPinReset: String
    lateinit var msgHostKeyCleared: String
    lateinit var msgPasswordEncryptFailed: String
    lateinit var optionsAndPrivacyButton: String
    lateinit var optionsAndPrivacyTitle: String
    lateinit var optionsAndPrivacyCloseCd: String
    lateinit var optionsSectionTitle: String
    lateinit var optionLanguageLabel: String
    lateinit var optionLanguageKo: String
    lateinit var optionLanguageEn: String
    lateinit var optionWakeLockLabel: String
    lateinit var optionWakeLock1h: String
    lateinit var optionWakeLockUnlimited: String
    lateinit var optionWakeLockDesc: String
    lateinit var guideSectionTitle: String
    lateinit var guideHomeHint: String
    lateinit var guideTabsHint: String
    lateinit var optionTmuxBridgeLabel: String
    lateinit var optionTmuxBridgeOff: String
    lateinit var optionTmuxBridgeOn: String
    lateinit var optionTmuxBridgeDesc: String
    lateinit var optionTmuxBridgeWarnTitle: String
    lateinit var optionTmuxBridgeWarnMsg: String
    lateinit var optionTmuxBridgeWarnConfirm: String
    lateinit var privacySectionTitle: String
    lateinit var privacyLoadFailed: String
    lateinit var connectingSsh: String
    lateinit var tofuNote: String
    lateinit var sshErrorTitle: (String) -> String
    lateinit var unknownError: String
    lateinit var closeTab: String
    lateinit var editHostHintInError: String
    lateinit var tmuxMenuCd: String
    lateinit var fontSmallerCd: String
    lateinit var fontLargerCd: String
    lateinit var keyboardCd: String
    lateinit var oneShotModifier: (Boolean, Boolean) -> String
    lateinit var emptyTerminalTitle: String
    lateinit var emptyTerminalBody: String
    lateinit var goToSnippets: String
    lateinit var terminalTextClipLabel: String
    lateinit var toastCopiedTerminal: String
    lateinit var toastClipboardEmpty: String
    lateinit var toastClipboardNoPasteText: String
    lateinit var shareTerminalTextTitle: String
    lateinit var actionCopy: String
    lateinit var actionPaste: String
    lateinit var actionSelectAll: String
    lateinit var actionShare: String
    lateinit var selectionTitleEmpty: String
    lateinit var selectionTitleCount: (Int) -> String
    lateinit var hudPaneResize: (String) -> String
    lateinit var hudPaneSelect: (String) -> String
    lateinit var unexpectedDisconnectMsg: (String) -> String
    lateinit var msgUnexpectedDisconnect: String
    lateinit var msgSessionExitedWithReason: (String, String) -> String
    lateinit var msgSessionExited: (String, Int) -> String
    lateinit var msgAllTabsClosed: String
    lateinit var msgTailscaleAuthRequired: String
    lateinit var tmuxSheetSubtitle: String
    lateinit var tmuxSheetDesc: String
    lateinit var tmuxSheetIntro: String
    lateinit var tmuxSectionPanes: String
    lateinit var tmuxSectionBuffer: String
    lateinit var tmuxSectionSession: String
    lateinit var tmuxSplitRight: String
    lateinit var tmuxSplitDown: String
    lateinit var tmuxNewWindow: String
    lateinit var tmuxRenameWindow: String
    lateinit var tmuxZoomPane: String
    lateinit var tmuxKillPane: String
    lateinit var tmuxKillWindow: String
    lateinit var tmuxNextPane: String
    lateinit var tmuxLastPane: String
    lateinit var tmuxSwapPrev: String
    lateinit var tmuxSwapNext: String
    lateinit var tmuxRotatePanes: String
    lateinit var tmuxNextLayout: String
    lateinit var tmuxBreakPane: String
    lateinit var tmuxFindWindow: String
    lateinit var tmuxPrevWindow: String
    lateinit var tmuxNextWindow: String
    lateinit var tmuxLastWindow: String
    lateinit var tmuxChooseTree: String
    lateinit var tmuxCopyMode: String
    lateinit var tmuxCopyModeHint: String
    lateinit var tmuxPasteBuffer: String
    lateinit var tmuxPasteBufferHint: String
    lateinit var tmuxListBuffers: String
    lateinit var tmuxDeleteBuffer: String
    lateinit var tmuxSessionList: String
    lateinit var tmuxDetach: String
    lateinit var tmuxClock: String
    lateinit var tmuxShowMessages: String
    lateinit var tmuxListKeys: String
    lateinit var tmuxCommandPrompt: String
    lateinit var tmuxCommandPromptHint: String
    lateinit var tmuxPrefixFootnote: String
    lateinit var tmuxNeedConnected: String
    lateinit var tmuxRenameDialogTitle: String
    lateinit var tmuxRenameDialogDesc: String
    lateinit var tmuxRenameDialogPlaceholder: String
    lateinit var tmuxCommandDialogTitle: String
    lateinit var tmuxCommandDialogDesc: String
    lateinit var copyModeBadge: String
    lateinit var copyModeHint: String
    lateinit var copyModeExit: String
    lateinit var copyModeCursorMove: String
    lateinit var copyModeDrag: String
    lateinit var copyModeToggleSelect: String
    lateinit var copyModeCopyAndExit: String
    lateinit var copyModeCopiedMsg: String
    lateinit var copyModeSearch: String
    lateinit var copyModeLineStart: String
    lateinit var copyModeLineEnd: String
    lateinit var copyModeSearchDialogTitle: String
    lateinit var copyModeSearchDialogDesc: String
    lateinit var copyModeSearchPlaceholder: String
    lateinit var sftpHostSelect: String
    lateinit var sftpHostChangeCd: String
    lateinit var sftpNoHostsTitle: String
    lateinit var sftpNoHostsBody: String
    lateinit var sftpRegisterHost: String
    lateinit var sftpConnectingDesc: String
    lateinit var sftpErrorTitle: String
    lateinit var sftpReconnect: String
    lateinit var sftpPreparingConnection: String
    lateinit var sftpEmptyFolder: String
    lateinit var sftpEmptyFolderHint: String
    lateinit var sftpParentFolderCd: String
    lateinit var sftpSortCd: String
    lateinit var sftpSortNewest: String
    lateinit var sftpSortOldest: String
    lateinit var sftpSortNameAsc: String
    lateinit var sftpSortNameDesc: String
    lateinit var sftpUploadCd: String
    lateinit var sftpNewFolderCd: String
    lateinit var sftpNewFileCd: String
    lateinit var sftpRefreshCd: String
    lateinit var sftpPendingCopy: (String) -> String
    lateinit var sftpPendingMove: (String) -> String
    lateinit var sftpPendingHint: String
    lateinit var sftpPasteHere: String
    lateinit var sftpCancelPendingCd: String
    lateinit var sftpDismissErrorCd: String
    lateinit var sftpFolderLabel: String
    lateinit var sftpLinkBadge: String
    lateinit var sftpActionImageView: String
    lateinit var sftpActionVideoPlay: String
    lateinit var sftpActionEdit: String
    lateinit var sftpRowMenuCd: (String) -> String
    lateinit var sftpDownload: String
    lateinit var sftpRename: String
    lateinit var sftpCopy: String
    lateinit var sftpMove: String
    lateinit var sftpCopyPath: String
    lateinit var sftpCancelTransferCd: String
    lateinit var sftpNewFolderTitle: String
    lateinit var sftpNewFolderDesc: (String) -> String
    lateinit var sftpNewFolderPlaceholder: String
    lateinit var sftpNewFileTitle: String
    lateinit var sftpNewFileDesc: String
    lateinit var sftpNewFilePlaceholder: String
    lateinit var sftpRenameTitle: String
    lateinit var sftpRenameDesc: (String) -> String
    lateinit var sftpRenamePlaceholder: String
    lateinit var sftpDeleteTitle: String
    lateinit var sftpDeleteDirMsg: (String) -> String
    lateinit var sftpDeleteFileMsg: (String) -> String
    lateinit var sftpNameValidationError: String
    lateinit var sftpNoDateInfo: String
    lateinit var sftpClipPathLabel: String
    lateinit var sftpMsgCopiedPath: (String) -> String
    lateinit var sftpMsgCopyPathFailed: String
    lateinit var sftpMsgNotConnected: String
    lateinit var sftpMsgBusy: String
    lateinit var sftpMsgRenamed: String
    lateinit var sftpMsgDeleted: (String) -> String
    lateinit var sftpMsgFolderCreated: String
    lateinit var sftpMsgFileCreated: (String) -> String
    lateinit var sftpMsgFileExists: String
    lateinit var sftpMsgPendingSet: (String, Boolean) -> String
    lateinit var sftpMsgOtherHostPaste: String
    lateinit var sftpMsgSameLocationPaste: String
    lateinit var sftpMsgSubfolderPaste: String
    lateinit var sftpMsgSourceMissing: String
    lateinit var sftpMsgTargetExists: String
    lateinit var sftpMsgPasteDone: (String, Boolean) -> String
    lateinit var sftpMsgUnsupportedFormat: String
    lateinit var sftpMsgLoadingText: String
    lateinit var sftpMsgDownloadingVideo: String
    lateinit var sftpMsgDownloadingImage: String
    lateinit var sftpMsgCancellingTransfer: String
    lateinit var sftpMsgMediaCancelled: String
    lateinit var sftpMsgDownloadCancelled: String
    lateinit var sftpMsgUploading: (String) -> String
    lateinit var sftpMsgUploaded: (String) -> String
    lateinit var sftpMsgReadNameFailed: String
    lateinit var sftpMsgInvalidUploadName: String
    lateinit var sftpMsgCannotReadFile: String
    lateinit var sftpMsgDownloadingFile: (String) -> String
    lateinit var sftpMsgFolderDownloadUnsupported: String
    lateinit var sftpMsgCannotWriteDest: String
    lateinit var sftpMsgDownloaded: (String) -> String
    lateinit var sftpMsgSaveFailed: (String) -> String
    lateinit var sftpMsgBusyReadingDir: String
    lateinit var sftpMsgBusyRenaming: String
    lateinit var sftpMsgBusyDeleting: String
    lateinit var sftpMsgBusyCreatingFolder: String
    lateinit var sftpMsgBusyCreatingFile: String
    lateinit var sftpMsgBusyCopying: String
    lateinit var sftpMsgBusyMoving: String
    lateinit var sftpMsgBusyReconnecting: String
    lateinit var sftpMsgSaveDisconnected: String
    lateinit var sftpMsgInvalidName: String
    lateinit var editorCloseCd: String
    lateinit var editorUndoCd: String
    lateinit var editorRedoCd: String
    lateinit var editorPreview: String
    lateinit var editorUnsaved: String
    lateinit var editorMarkdownBadge: String
    lateinit var editorMarkdownHint: String
    lateinit var editorSaveErrorPrefix: (String) -> String
    lateinit var editorStatusPython: String
    lateinit var editorStatusMarkdown: String
    lateinit var editorStatusCode: String
    lateinit var editorStatusText: String
    lateinit var editorCharLineCount: (Int, Int) -> String
    lateinit var editorSaveChoiceTitle: String
    lateinit var editorSaveChoiceDesc: (String) -> String
    lateinit var editorOverwrite: String
    lateinit var editorSaveAs: String
    lateinit var editorSaveAsDesc: (String) -> String
    lateinit var editorSaveAsPlaceholder: String
    lateinit var editorSaveAsSameNameError: String
    lateinit var editorSaveAsConfirm: String
    lateinit var editorDiscardTitle: String
    lateinit var editorDiscardMsg: (String) -> String
    lateinit var editorDiscardConfirm: String
    lateinit var editorMsgSaved: (String) -> String
    lateinit var editorMsgSavedAs: (String) -> String
    lateinit var editorMsgSaveFailed: (String) -> String
    lateinit var editorClipLabel: String
    lateinit var imageCloseCd: String
    lateinit var imageLabel: String
    lateinit var imageZoomResetCd: String
    lateinit var imagePinchHint: String
    lateinit var imageLoading: String
    lateinit var imageLoadErrorTitle: String
    lateinit var imageDecodeError: String
    lateinit var imageDisplayError: (String) -> String
    lateinit var backToFileList: String
    lateinit var imageFooterHint: String
    lateinit var videoCloseCd: String
    lateinit var videoSubtitle: String
    lateinit var videoCacheLabel: String
    lateinit var videoPreparing: String
    lateinit var videoPlayErrorTitle: String
    lateinit var videoCodecError: (Int, Int) -> String
    lateinit var videoOpenError: (String) -> String
    lateinit var videoStartError: (String) -> String
    lateinit var videoUnsupportedDevice: String
    lateinit var errInvalidRemoteName: String
    lateinit var errRemoteNameTooLong: String
    lateinit var errBinaryFile: String
    lateinit var errNotUtf8: String
    lateinit var errTextTooLarge: (Double) -> String
    lateinit var errSftpDisconnected: String
    lateinit var errDownloadCancelled: String
    lateinit var errUploadExists: String
    lateinit var errTailscaleCheck: (String) -> String
    lateinit var errHostKeyChanged: String
    lateinit var errAuthFailed: String
    lateinit var errTimeout: String
    lateinit var errConnectionRefused: String
    lateinit var errHostNotFound: String
    lateinit var errNetworkUnreachable: String
    lateinit var errAlgoNegotiation: (String) -> String
    lateinit var errSessionClosed: String
    lateinit var errKeyExchange: (String) -> String
    lateinit var errSshGeneric: (String) -> String
    lateinit var errSftpNoSuchFile: String
    lateinit var errSftpPermDenied: String
    lateinit var errSftpFailure: String
    lateinit var errSftpUnsupported: String
    lateinit var errSftpGeneric: (String) -> String
    lateinit var errSshSendFailed: (String) -> String
    lateinit var errSshUnexpectedDrop: String
    lateinit var errSshDroppedAfter: (request: String, elapsedMs: Long) -> String
    lateinit var errSshUnexpectedDropWithDetail: (String) -> String
}

val KoreanStrings = AppStrings().apply {

        isKorean = true
        cancel = "취소"
        save = "저장"
        delete = "삭제"
        edit = "편집"
        close = "닫기"
        open = "열기"
        retry = "다시 시도"
        change = "변경"
        create = "만들기"
        execute = "실행"
        saving = "저장 중"
        saved = "저장됨"
        notifChannelName = "SSH 세션 유지"
        notifChannelDesc = "터미널·SFTP 세션이 활성화된 동안 백그라운드 연결을 유지합니다."
        notifTitle = "한털 SSH/SFTP 세션 유지 중"
        notifText = { ssh, sftp ->
            when {
                ssh > 0 && sftp > 0 -> "SSH ${ssh}개 · SFTP ${sftp}개 세션의 연결을 유지합니다."
                ssh > 0 -> "열린 SSH 세션 ${ssh}개의 연결을 유지합니다."
                else -> "열린 SFTP 세션 ${sftp}개의 연결을 유지합니다."
            }
        }
        agentChannelName = "에이전트 작업 알림"
        agentChannelDesc = "Antigravity·Claude Code 작업 완료, 입력 대기, 오류를 알립니다."
        agentTitlePermissionRequest = "권한 요청"
        agentTitleNotification = "알림"
        agentTitlePreCompact = "컨텍스트 압축"
        agentTitleStop = "작업 완료"
        agentTitleBlocked = "입력이 필요합니다"
        agentTitleDone = "작업 완료"
        agentTitleError = "작업 오류"
        agentReasonPermission = "권한 승인이 필요합니다."
        agentReasonQuestion = "질문에 답변이 필요합니다."
        agentReasonAuth = "인증이 필요합니다."
        agentReasonBlocked = "에이전트가 입력이나 승인을 기다리고 있습니다."
        agentReasonDone = "에이전트 작업이 완료되었습니다."
        agentReasonError = "에이전트 작업 중 오류가 발생했습니다."
        workspaceHomeCd = "스니펫과 호스트 설정"
        addTabTitle = "탭 추가"
        addTabSubtitle = "새 터미널이나 SFTP 파일 브라우저를 탭으로 엽니다"
        addTabCloseCd = "탭 추가 닫기"
        newTerminalTab = "새 터미널 탭"
        noHostsAddTabHint = "등록된 호스트가 없습니다. 왼쪽 위 ~/ 화면에서 호스트를 먼저 추가하세요."
        openSftpTab = "SFTP 탭 열기"
        openSftpTabSubtitle = "파일 탐색·편집·미리보기를 별도 탭에서"
        openSnippetsHosts = "스니펫과 호스트 설정 열기"
        trashCd = "탭 삭제 휴지통"
        trashReleaseToClose = "놓으면 닫힙니다"
        trashDropToClose = "여기에 놓아 닫기"
        trashHintRelease = "손을 떼면 이 탭을 닫습니다"
        trashHintReorder = "다른 탭에 놓으면 순서 변경 · 휴지통은 닫기 · 이름 칸은 이름 바꾸기"
        tabRenameTarget = "여기에 놓아 이름 바꾸기"
        tabRenameRelease = "놓으면 탭 이름을 바꿉니다"
        tabRenameHintRelease = "손을 떼면 새 이름을 입력할 수 있습니다"
        tabRenameDialogTitle = "탭 이름 바꾸기"
        tabRenameDialogDesc = "탭에 표시할 새 이름을 입력하세요. 탭을 닫을 때까지 유지됩니다."
        tabRenamePlaceholder = "새 탭 이름"
        snippetsTitle = "스니펫"
        snippetsSubtitle = "한 번 탭하면 연결된 터미널이 모두 열립니다"
        addSnippet = "스니펫 추가"
        snippetMenuCd = "스니펫 메뉴"
        snippetTerminalsSummary = { n -> "터미널 ${n}개 · 탭 ${n}개 열기" }
        deletedHost = "삭제된 호스트"
        moreTerminals = { n -> "+ ${n}개 터미널 더 있음" }
        launchAllHint = "한 번의 터치로 모두 열기"
        newSnippetTitle = "새 스니펫"
        editSnippetTitle = "스니펫 편집"
        snippetEditorSubtitle = "한 번 탭으로 함께 열 터미널을 구성하세요"
        snippetNameLabel = "스니펫 이름"
        snippetNamePlaceholder = "예: 아침 개발 환경"
        addTerminal = "터미널 추가"
        terminalIndex = { n -> "터미널 $n" }
        removeTerminalCd = "터미널 제거"
        hostLabel = "호스트"
        selectHost = "호스트 선택"
        hostListCd = "호스트 목록"
        tabTitleOptional = "탭 제목 (선택)"
        tabTitlePlaceholder = "예: 서버 로그"
        startCommandOptional = "시작 명령 (선택)"
        startCommandHint = "시작 명령은 셸이 열린 뒤 자동 입력됩니다. 명령에 tmux가 있으면 터치 제스처가 자동으로 켜집니다."
        terminalCountLabel = { n -> "${n}개 터미널" }
        errSnippetNameRequired = "스니펫 이름을 입력하세요."
        errSnippetItemRequired = "터미널을 하나 이상 추가하세요."
        errSnippetInvalidHost = "모든 터미널에 유효한 호스트를 선택하세요."
        deleteSnippetTitle = "스니펫 삭제"
        deleteSnippetMsg = { name -> "'$name' 스니펫을 삭제할까요?\n호스트 설정과 열린 터미널은 그대로 유지됩니다." }
        msgRegisterHostFirst = "먼저 [호스트]에서 SSH 접속 정보를 등록하세요."
        msgSnippetSaved = { name -> "'$name' 스니펫을 저장했습니다." }
        msgSnippetUpdated = { name -> "'$name' 스니펫을 수정했습니다." }
        msgSnippetDeleted = { name -> "'$name' 스니펫을 삭제했습니다." }
        msgSnippetEmpty = "스니펫에 터미널이 없습니다. 스니펫을 편집해 터미널을 추가하세요."
        msgSnippetSkippedHosts = { n -> "삭제된 호스트를 참조하는 터미널 ${n}개는 건너뛰었습니다." }
        msgNoLaunchableTerminal = "실행할 수 있는 터미널이 없습니다. 먼저 호스트를 등록하세요."
        hostsTitle = "호스트"
        hostsSubtitle = "비밀번호만으로 접속하는 간단한 SSH·SFTP 설정"
        addHost = "호스트 추가"
        editHostTitle = "호스트 편집"
        hostEditorSubtitle = "원격 로그인(SSH) 정보를 입력하세요."
        hostIpOrDomain = "호스트 IP 또는 도메인"
        hostIpPlaceholder = "예: 192.168.0.10 또는 server.local"
        usernameLabel = "사용자 이름"
        usernamePlaceholder = "원격 계정 이름"
        portLabel = "포트"
        passwordLabel = "비밀번호(보안상 비워 두고 tailscale up --ssh 이용 추천)"
        hidePasswordCd = "비밀번호 숨기기"
        showPasswordCd = "비밀번호 보기"
        hostKeyPinnedLabel = "SSH 호스트 키 지문이 저장되어 있습니다."
        resetKey = "키 초기화"
        deleteHostButton = "호스트 삭제"
        editHostCd = "호스트 편집"
        deleteHostCd = "호스트 삭제"
        deleteHostTitle = "호스트 삭제"
        deleteHostMsg = { addr -> "'$addr' 호스트를 삭제할까요?\n이 호스트를 참조하는 스니펫 항목도 함께 제거됩니다." }
        errHostRequired = "호스트 IP 또는 도메인을 입력하세요."
        errHostWhitespace = "호스트 주소에는 공백을 사용할 수 없습니다."
        errUsernameRequired = "사용자 이름을 입력하세요."
        errPortRange = "포트는 1~65535 사이의 숫자여야 합니다."
        msgHostAdded = "호스트를 추가했습니다."
        msgHostSaved = "호스트 설정을 저장했습니다."
        msgHostDeleted = { name -> "'$name' 호스트를 삭제했습니다." }
        msgHostAddressChangedPinReset = "주소가 변경되어 저장된 SSH 호스트 키를 초기화했습니다. 다음 접속 때 새 키를 저장합니다."
        msgHostKeyCleared = "저장된 호스트 키를 초기화했습니다. 다음 접속 때 서버 키를 새로 신뢰합니다."
        msgPasswordEncryptFailed = "기기 보안 저장소 오류로 이 호스트의 비밀번호는 비운 채 저장했습니다. 기존 다른 호스트의 비밀번호는 그대로 유지됩니다."
        optionsAndPrivacyButton = "옵션 · 기능 설명 · 개인정보 처리방침"
        optionsAndPrivacyTitle = "옵션 · 기능 설명 · 개인정보 처리방침"
        optionsAndPrivacyCloseCd = "옵션, 기능 설명 및 개인정보 처리방침 닫기"
        optionsSectionTitle = "앱 옵션"
        optionLanguageLabel = "언어"
        optionLanguageKo = "한국어"
        optionLanguageEn = "English"
        optionWakeLockLabel = "백그라운드 WakeLock 유지 시간"
        optionWakeLock1h = "1시간 (기본)"
        optionWakeLockUnlimited = "무기한"
        optionWakeLockDesc = "SFTP 전송이 1시간을 초과할 것으로 예상되면 앱이 자동으로 타임아웃을 늘리고, 완료 후 기본값으로 되돌립니다."
        guideSectionTitle = "기능 설명"
        guideHomeHint = "왼쪽 위의 ~/ 아이콘은 스니펫과 호스트 설정을 관리하는 홈 화면으로 돌아가는 버튼입니다."
        guideTabsHint = "탭을 길게 누른 채 드래그해 휴지통에 놓으면 탭이 닫히고, 이름 바꾸기 칸에 놓으면 탭 이름을 바꿀 수 있습니다."
        optionTmuxBridgeLabel = "tmux 알림 브리지 실행 (beta)"
        optionTmuxBridgeOff = "끄기 (기본)"
        optionTmuxBridgeOn = "켜기"
        optionTmuxBridgeDesc = "기본값(끄기)에서는 원격 서버에 보조 프로세스를 실행하지 않습니다. tmux 내부에서 Antigravity(OSC 7501) 알림을 받아야 할 때만 켜세요."
        optionTmuxBridgeWarnTitle = "tmux 알림 브리지 실행 (beta)"
        optionTmuxBridgeWarnMsg = "OSC 7501 알림 시퀀스는 tmux를 통과하지 못합니다. 이를 우회하기 위해 이 옵션을 켜면 원격 서버에 tmux pipe-pane 보조 프로세스와 임시 FIFO가 실행됩니다.\n\n원격 서버에 보조 프로세스를 실행하는 것에 동의하고 이 옵션을 켜시겠습니까?"
        optionTmuxBridgeWarnConfirm = "예"
        privacySectionTitle = "개인정보 처리방침"
        privacyLoadFailed = "개인정보 처리방침을 불러오지 못했습니다."
        connectingSsh = "SSH 연결 중…"
        tofuNote = "처음 접속하는 서버라면 호스트 키 지문을 안전하게 저장합니다."
        sshErrorTitle = { title -> "'$title' SSH 연결에 문제가 있습니다" }
        unknownError = "알 수 없는 오류"
        closeTab = "탭 닫기"
        editHostHintInError = "비밀번호·포트를 바꾸려면 ~/ 홈의 [호스트]에서 편집하세요."
        tmuxMenuCd = "tmux 메뉴"
        fontSmallerCd = "글자 크기 줄이기"
        fontLargerCd = "글자 크기 키우기"
        keyboardCd = "키보드"
        oneShotModifier = { ctrl, alt ->
            buildString {
                append("1회성: ")
                if (ctrl) append("Ctrl ")
                if (alt) append("Alt ")
                append("· 다음 키에만 적용")
            }
        }
        emptyTerminalTitle = "열린 터미널이 없습니다"
        emptyTerminalBody = "스니펫 카드를 탭하면 연결된 터미널이\n여러 탭으로 동시에 열립니다."
        goToSnippets = "스니펫 보러 가기"
        terminalTextClipLabel = "터미널 텍스트"
        toastCopiedTerminal = "터미널 텍스트를 복사했습니다"
        toastClipboardEmpty = "클립보드가 비어 있습니다"
        toastClipboardNoPasteText = "클립보드에 붙여넣을 텍스트가 없습니다"
        shareTerminalTextTitle = "터미널 텍스트 공유"
        actionCopy = "복사"
        actionPaste = "붙여넣기"
        actionSelectAll = "모두 선택"
        actionShare = "공유"
        selectionTitleEmpty = "텍스트 선택"
        selectionTitleCount = { n -> "${n}자 선택" }
        hudPaneResize = { dir -> "팬 크기 $dir" }
        hudPaneSelect = { dir -> "팬 선택 $dir" }
        unexpectedDisconnectMsg = { reason -> "$reason 탭은 유지됩니다. 다시 시도하거나 길게 눌러 휴지통으로 닫으세요." }
        msgUnexpectedDisconnect = "SSH 연결이 예기치 않게 끊어졌습니다. 탭은 그대로 유지합니다."
        msgSessionExitedWithReason = { title, first -> "'$title' SSH 연결이 종료되어 탭을 닫았습니다. $first" }
        msgSessionExited = { title, code -> "'$title' 셸이 종료되어 탭을 닫았습니다." + if (code >= 0) " (exit $code)" else "" }
        msgAllTabsClosed = "모든 탭을 닫았습니다."
        msgTailscaleAuthRequired = "Tailscale SSH 추가 인증이 필요합니다. 열린 브라우저에서 승인한 뒤 다시 시도하세요."
        tmuxSheetSubtitle = "터치로 제어하기"
        tmuxSheetDesc = "팬을 탭해 선택하고 칸막이를 끌어 크기를 바꿉니다 · 프리픽스 Ctrl+B"
        tmuxSheetIntro = "tmux 기능 목록. 터미널 창에서 Ctrl+B 혹은 목록에서 터치로도 사용 가능. 팬 선택과 크기 변경은 팬을 탭하거나 칸막이를 끌어서 조정 가능"
        tmuxSectionPanes = "창과 팬"
        tmuxSectionBuffer = "복사와 버퍼"
        tmuxSectionSession = "세션과 기타"
        tmuxSplitRight = "좌우로 분할"
        tmuxSplitDown = "위아래로 분할"
        tmuxNewWindow = "새 창 열기"
        tmuxRenameWindow = "창 이름 변경"
        tmuxZoomPane = "팬 확대/축소"
        tmuxKillPane = "팬 닫기"
        tmuxKillWindow = "창 닫기"
        tmuxNextPane = "다음 팬"
        tmuxLastPane = "마지막 사용 팬으로 전환"
        tmuxSwapPrev = "팬을 이전 위치와 바꾸기"
        tmuxSwapNext = "팬을 다음 위치와 바꾸기"
        tmuxRotatePanes = "팬 위치 회전"
        tmuxNextLayout = "다음 배치 배열로 전환"
        tmuxBreakPane = "팬을 새 창으로 분리"
        tmuxFindWindow = "창 찾기"
        tmuxPrevWindow = "이전 창"
        tmuxNextWindow = "다음 창"
        tmuxLastWindow = "마지막 창"
        tmuxChooseTree = "트리에서 선택"
        tmuxCopyMode = "복사 모드"
        tmuxCopyModeHint = "스크롤·선택을 터치로"
        tmuxPasteBuffer = "버퍼 붙여넣기"
        tmuxPasteBufferHint = "tmux 버퍼 → 현재 팬"
        tmuxListBuffers = "버퍼 목록에서 선택"
        tmuxDeleteBuffer = "버퍼 삭제"
        tmuxSessionList = "세션 목록"
        tmuxDetach = "클라이언트 분리"
        tmuxClock = "시계 표시"
        tmuxShowMessages = "메시지 보기"
        tmuxListKeys = "단축키 목록 보기"
        tmuxCommandPrompt = "tmux 명령 직접 입력"
        tmuxCommandPromptHint = "명령 팔레트 (:)"
        tmuxPrefixFootnote = "메뉴 동작은 tmux 프리픽스(Ctrl+B)를 앱이 대신 보냅니다. 반드시 tmux 세션 안에서 사용하세요."
        tmuxNeedConnected = "tmux 제어는 SSH에 연결된 뒤 사용할 수 있습니다."
        tmuxRenameDialogTitle = "창 이름 변경"
        tmuxRenameDialogDesc = "tmux 창 이름을 입력하세요. 한글도 그대로 전달됩니다."
        tmuxRenameDialogPlaceholder = "예: 서버 로그"
        tmuxCommandDialogTitle = "tmux 명령 입력"
        tmuxCommandDialogDesc = "명령 팔레트(:)로 전달됩니다. 메뉴에 없는 tmux 명령도 터치로 실행할 수 있습니다."
        copyModeBadge = "복사 모드"
        copyModeHint = "왼쪽 패드를 드래그해 커서를 옮기고 [선택 시작] → [복사]를 누르세요"
        copyModeExit = "모드 종료(q)"
        copyModeCursorMove = "커서 이동"
        copyModeDrag = "드래그"
        copyModeToggleSelect = "선택 시작/해제"
        copyModeCopyAndExit = "복사 후 종료"
        copyModeCopiedMsg = "tmux 복사 버퍼에 저장했습니다. [tmux → 버퍼 붙여넣기]로 붙여넣으세요."
        copyModeSearch = "검색"
        copyModeLineStart = "줄 시작"
        copyModeLineEnd = "줄 끝"
        copyModeSearchDialogTitle = "복사 모드에서 검색"
        copyModeSearchDialogDesc = "아래 방향으로 찾을 문자열을 입력하세요. tmux 기본 vi 키 테이블 기준입니다."
        copyModeSearchPlaceholder = "검색어"
        sftpHostSelect = "호스트 선택"
        sftpHostChangeCd = "호스트 변경"
        sftpNoHostsTitle = "SFTP로 파일을 관리하세요"
        sftpNoHostsBody = "터미널과 같은 호스트 정보로 원격 서버 폴더에 접속합니다.\n파일 이동·복사·삭제·이름 변경·경로 복사, 내장 편집기,\n이미지와 동영상 미리보기를 지원합니다."
        sftpRegisterHost = "호스트 등록"
        sftpConnectingDesc = "비밀번호로 로그인하고 원격 폴더를 읽는 중입니다."
        sftpErrorTitle = "SFTP에 연결하지 못했습니다"
        sftpReconnect = "다시 연결"
        sftpPreparingConnection = "SSH 연결 준비 중…"
        sftpEmptyFolder = "빈 폴더입니다"
        sftpEmptyFolderHint = "오른쪽 위 버튼으로 새 폴더나 파일을 만들 수 있습니다."
        sftpParentFolderCd = "상위 폴더"
        sftpSortCd = "정렬 방식"
        sftpSortNewest = "최근 수정순"
        sftpSortOldest = "오래된 수정순"
        sftpSortNameAsc = "이름 A→Z"
        sftpSortNameDesc = "이름 Z→A"
        sftpUploadCd = "파일 업로드"
        sftpNewFolderCd = "새 폴더"
        sftpNewFileCd = "새 파일"
        sftpRefreshCd = "새로고침"
        sftpPendingCopy = { name -> "'$name' 복사 준비됨" }
        sftpPendingMove = { name -> "'$name' 이동 준비됨" }
        sftpPendingHint = "원하는 폴더로 이동한 뒤 붙여넣으세요."
        sftpPasteHere = "여기에 붙여넣기"
        sftpCancelPendingCd = "복사·이동 취소"
        sftpDismissErrorCd = "오류 닫기"
        sftpFolderLabel = "폴더"
        sftpLinkBadge = "링크"
        sftpActionImageView = "이미지 보기"
        sftpActionVideoPlay = "동영상 재생"
        sftpActionEdit = "편집"
        sftpRowMenuCd = { name -> "$name 작업 메뉴" }
        sftpDownload = "다운로드"
        sftpRename = "이름 바꾸기"
        sftpCopy = "복사"
        sftpMove = "이동"
        sftpCopyPath = "경로 복사"
        sftpCancelTransferCd = "전송 취소 및 임시 파일 삭제"
        sftpNewFolderTitle = "새 폴더"
        sftpNewFolderDesc = { path -> "현재 폴더($path) 안에 만들 폴더 이름을 입력하세요." }
        sftpNewFolderPlaceholder = "예: 프로젝트"
        sftpNewFileTitle = "새 파일"
        sftpNewFileDesc = "빈 UTF-8 텍스트 파일을 만듭니다. 만든 뒤 파일을 탭해 바로 편집할 수 있습니다."
        sftpNewFilePlaceholder = "예: notes.md 또는 script.py"
        sftpRenameTitle = "이름 바꾸기"
        sftpRenameDesc = { name -> "'$name'의 새 이름을 입력하세요. 같은 폴더 안에서 이름이 바뀝니다." }
        sftpRenamePlaceholder = "새 이름"
        sftpDeleteTitle = "원격 항목 삭제"
        sftpDeleteDirMsg = { name -> "'$name' 폴더와 그 안의 모든 파일을 원격에서 삭제합니다. 되돌릴 수 없습니다. 계속할까요?" }
        sftpDeleteFileMsg = { name -> "'$name' 항목을 원격에서 삭제합니다. 되돌릴 수 없습니다. 계속할까요?" }
        sftpNameValidationError = "이름을 입력하세요. / 문자는 사용할 수 없습니다."
        sftpNoDateInfo = "날짜 정보 없음"
        sftpClipPathLabel = "원격 파일 경로"
        sftpMsgCopiedPath = { p -> "파일 경로를 복사했습니다: $p" }
        sftpMsgCopyPathFailed = "경로를 클립보드에 복사하지 못했습니다."
        sftpMsgNotConnected = "SFTP에 연결되어 있지 않습니다."
        sftpMsgBusy = "다른 작업이 진행 중입니다. 잠시 후 다시 시도하세요."
        sftpMsgRenamed = "이름을 변경했습니다."
        sftpMsgDeleted = { name -> "'$name' 삭제 완료" }
        sftpMsgFolderCreated = "폴더를 만들었습니다."
        sftpMsgFileCreated = { name -> "'$name' 파일을 만들었습니다." }
        sftpMsgFileExists = "같은 이름의 항목이 이미 있습니다."
        sftpMsgPendingSet = { name, isCopy -> "'$name' ${if (isCopy) "복사" else "이동"} 준비 완료. 대상 폴더로 이동한 뒤 [붙여넣기]를 누르세요." }
        sftpMsgOtherHostPaste = "다른 호스트의 항목에는 붙여넣을 수 없습니다."
        sftpMsgSameLocationPaste = "이미 같은 위치에 있습니다. 다른 폴더로 이동한 뒤 붙여넣으세요."
        sftpMsgSubfolderPaste = "폴더를 자기 자신의 하위 폴더로 복사하거나 이동할 수 없습니다."
        sftpMsgSourceMissing = "원본 항목을 찾을 수 없습니다. 이동·변경되었을 수 있습니다."
        sftpMsgTargetExists = "대상 폴더에 같은 이름의 항목이 이미 있습니다."
        sftpMsgPasteDone = { name, isCopy -> "'$name' ${if (isCopy) "복사" else "이동"} 완료" }
        sftpMsgUnsupportedFormat = "이 형식은 내장 미리보기에서 열 수 없습니다. 이미지·동영상·UTF-8 텍스트 파일을 지원합니다."
        sftpMsgLoadingText = "텍스트 불러오는 중…"
        sftpMsgDownloadingVideo = "동영상 다운로드 중…"
        sftpMsgDownloadingImage = "이미지 불러오는 중…"
        sftpMsgCancellingTransfer = "전송 취소 중…"
        sftpMsgMediaCancelled = "미디어 다운로드를 취소하고 임시 캐시를 삭제했습니다."
        sftpMsgDownloadCancelled = "다운로드를 취소하고 받던 파일을 삭제했습니다."
        sftpMsgUploading = { name -> "'$name' 업로드 중…" }
        sftpMsgUploaded = { name -> "'$name' 파일을 현재 폴더에 업로드했습니다." }
        sftpMsgReadNameFailed = "선택한 파일의 이름을 읽지 못했습니다."
        sftpMsgInvalidUploadName = "업로드할 수 없는 파일 이름입니다."
        sftpMsgCannotReadFile = "선택한 파일을 읽을 수 없습니다."
        sftpMsgDownloadingFile = { name -> "'$name' 다운로드 중…" }
        sftpMsgFolderDownloadUnsupported = "폴더째 다운로드는 아직 지원되지 않습니다. 폴더 안의 파일을 개별 다운로드하세요."
        sftpMsgCannotWriteDest = "선택한 저장 위치에 파일을 쓸 수 없습니다."
        sftpMsgDownloaded = { name -> "'$name' 파일을 기기에 다운로드했습니다." }
        sftpMsgSaveFailed = { reason -> "파일을 저장하지 못했습니다: $reason" }
        sftpMsgBusyReadingDir = "디렉터리 읽는 중…"
        sftpMsgBusyRenaming = "이름 변경 중…"
        sftpMsgBusyDeleting = "삭제 중…"
        sftpMsgBusyCreatingFolder = "폴더 만드는 중…"
        sftpMsgBusyCreatingFile = "새 파일 만드는 중…"
        sftpMsgBusyCopying = "복사 중…"
        sftpMsgBusyMoving = "이동 중…"
        sftpMsgBusyReconnecting = "다시 연결 중…"
        sftpMsgSaveDisconnected = "SFTP 연결이 끊어졌습니다. 파일을 다시 연 뒤 저장하세요."
        sftpMsgInvalidName = "사용할 수 없는 이름입니다."
        editorCloseCd = "편집기 닫기"
        editorUndoCd = "실행 취소"
        editorRedoCd = "다시 실행"
        editorPreview = "미리보기"
        editorUnsaved = "저장되지 않은 변경 있음"
        editorMarkdownBadge = "MARKDOWN"
        editorMarkdownHint = "Markdown 원본을 편집 중입니다. [미리보기]로 렌더링을 확인하세요."
        editorSaveErrorPrefix = { msg -> "저장 오류: $msg" }
        editorStatusPython = "Python 편집 · UTF-8 · 줄바꿈 LF"
        editorStatusMarkdown = "Markdown 편집 · UTF-8 · 줄바꿈 LF"
        editorStatusCode = "코드 편집 · UTF-8 · 줄바꿈 LF"
        editorStatusText = "텍스트 편집 · UTF-8 · 줄바꿈 LF"
        editorCharLineCount = { chars, lines -> "${chars}자 · ${lines}줄" }
        editorSaveChoiceTitle = "어떻게 저장할까요?"
        editorSaveChoiceDesc = { name -> "'$name'을(를) 현재 원격 파일에 덮어쓸지, 같은 폴더에 새 이름으로 저장할지 선택하세요." }
        editorOverwrite = "현재 파일에 덮어쓰기"
        editorSaveAs = "새 이름으로 저장"
        editorSaveAsDesc = { name -> "현재 폴더에 새 파일로 저장합니다. 원본 '$name' 파일은 그대로 유지됩니다." }
        editorSaveAsPlaceholder = "새 파일 이름"
        editorSaveAsSameNameError = "현재 이름과 다른 이름을 입력하세요. 같은 이름은 [덮어쓰기]로 저장합니다."
        editorSaveAsConfirm = "이 이름으로 저장"
        editorDiscardTitle = "저장하지 않은 변경"
        editorDiscardMsg = { name -> "'$name'에 저장하지 않은 변경 내용이 있습니다.\n지금 닫으면 변경 내용이 사라집니다." }
        editorDiscardConfirm = "저장 안 함"
        editorMsgSaved = { name -> "'$name' 파일을 저장했습니다." }
        editorMsgSavedAs = { name -> "'$name' 이름으로 새 파일을 저장했습니다." }
        editorMsgSaveFailed = { err -> "저장하지 못했습니다: $err" }
        editorClipLabel = "한털 편집기"
        imageCloseCd = "이미지 닫기"
        imageLabel = "이미지"
        imageZoomResetCd = "확대 초기화"
        imagePinchHint = "두 손가락으로 확대"
        imageLoading = "이미지를 불러오는 중…"
        imageLoadErrorTitle = "이미지를 표시할 수 없습니다"
        imageDecodeError = "이미지 디코더가 이 형식을 지원하지 않거나 파일이 손상되었습니다."
        imageDisplayError = { msg -> "이미지를 표시하지 못했습니다: $msg" }
        backToFileList = "파일 목록으로 돌아가기"
        imageFooterHint = "두 손가락으로 확대·이동 · 확대한 뒤 한 손가락으로 드래그"
        videoCloseCd = "동영상 닫기"
        videoSubtitle = "동영상 재생 · 화면을 탭하면 재생바가 나타납니다"
        videoCacheLabel = "임시 캐시 재생"
        videoPreparing = "동영상을 준비하는 중…"
        videoPlayErrorTitle = "재생할 수 없습니다"
        videoCodecError = { w, e -> "동영상을 재생할 수 없습니다. 이 기기의 디코더가 지원하지 않는 코덱이거나 손상된 파일일 수 있습니다. (오류 $w/$e)" }
        videoOpenError = { msg -> "동영상을 열지 못했습니다: $msg" }
        videoStartError = { msg -> "동영상을 재생하지 못했습니다: $msg" }
        videoUnsupportedDevice = "이 영상은 이 기기의 디코더가 지원하지 않는 형식이나 해상도입니다."
        errInvalidRemoteName = "파일 이름에 / 는 사용할 수 없고, 빈 이름이나 . / .. 는 사용할 수 없습니다."
        errRemoteNameTooLong = "파일 이름이 너무 깁니다."
        errBinaryFile = "바이너리 파일로 보여 텍스트 편집기로 열 수 없습니다."
        errNotUtf8 = "UTF-8 텍스트 파일이 아닙니다. 내장 편집기는 UTF-8 파일을 지원합니다."
        errTextTooLarge = { mb -> "텍스트가 너무 큽니다. 내장 편집기는 $mb MB 이하의 텍스트 파일을 지원합니다." }
        errSftpDisconnected = "SSH 연결이 끊어졌습니다. 새로고침하여 다시 연결하세요."
        errDownloadCancelled = "다운로드를 취소했습니다."
        errUploadExists = "원격 폴더에 같은 이름의 파일이 이미 있습니다. 이름을 바꾸거나 기존 파일을 삭제한 뒤 다시 시도하세요."
        errTailscaleCheck = { url -> "Tailscale SSH 추가 인증이 필요합니다. 열린 브라우저에서 승인한 뒤 다시 시도하세요.\n$url" }
        errHostKeyChanged = "호스트 키가 이전 접속 때와 다릅니다. 중간자 공격일 수 있어 연결을 중단했습니다.\n서버 재설치 등으로 키가 정말 바뀌었다면 [호스트] 편집에서 이 호스트의 저장된 키를 초기화한 뒤 다시 연결하세요."
        errAuthFailed = "인증에 실패했습니다. 사용자 이름과 비밀번호를 확인하세요."
        errTimeout = "서버 응답 시간이 초과되었습니다. 주소·포트·네트워크를 확인하세요."
        errConnectionRefused = "연결이 거부되었습니다. 원격 서버의 SSH 서비스가 켜져 있는지, 포트가 맞는지 확인하세요."
        errHostNotFound = "호스트를 찾을 수 없습니다. IP 주소나 도메인, 네트워크 연결을 확인하세요."
        errNetworkUnreachable = "네트워크에 연결할 수 없습니다. 같은 Wi‑Fi/VPN에 연결되어 있는지 확인하세요."
        errAlgoNegotiation = { raw -> "SSH 알고리즘 협상에 실패했습니다. 서버의 sshd 설정과 버전을 확인하세요.\n($raw)" }
        errSessionClosed = "SSH 연결이 종료되었습니다."
        errKeyExchange = { raw -> "SSH 키 교환에 실패했습니다.\n($raw)" }
        errSshGeneric = { raw -> "SSH 오류: $raw" }
        errSftpNoSuchFile = "원격에 해당 파일이나 폴더가 없습니다."
        errSftpPermDenied = "원격에서 권한이 거부되었습니다."
        errSftpFailure = "원격 작업이 실패했습니다. (SFTP_FAILURE)"
        errSftpUnsupported = "원격 작업이 지원되지 않습니다."
        errSftpGeneric = { msg -> "SFTP 오류: $msg" }
        errSshSendFailed = { msg -> "SSH 입력을 보내지 못했습니다: $msg" }
    errSshUnexpectedDrop = "SSH 연결이 예기치 않게 끊어졌습니다. 원격 셸이 종료 상태를 보내지 않았습니다. 네트워크를 확인한 뒤 다시 시도하세요."
    errSshDroppedAfter = { request, elapsedMs -> "직전에 보낸 요청: $request\n연결 종료까지 ${elapsedMs}ms" }
    errSshUnexpectedDropWithDetail = { msg -> "SSH 연결이 예기치 않게 끊어졌습니다. $msg 탭은 유지되며 다시 시도할 수 있습니다." }
}

val EnglishStrings = AppStrings().apply {

        isKorean = false
        cancel = "Cancel"
        save = "Save"
        delete = "Delete"
        edit = "Edit"
        close = "Close"
        open = "Open"
        retry = "Retry"
        change = "Change"
        create = "Create"
        execute = "Run"
        saving = "Saving"
        saved = "Saved"
        notifChannelName = "SSH Session Keep-Alive"
        notifChannelDesc = "Keeps background connections alive while SSH or SFTP sessions are active."
        notifTitle = "HANTER SSH/SFTP Active"
        notifText = { ssh, sftp ->
            when {
                ssh > 0 && sftp > 0 -> "Keeping $ssh SSH and $sftp SFTP session(s) connected."
                ssh > 0 -> "Keeping $ssh open SSH session(s) connected."
                else -> "Keeping $sftp open SFTP session(s) connected."
            }
        }
        agentChannelName = "Agent task alerts"
        agentChannelDesc = "Alerts for Antigravity and Claude Code completion, input requests, and errors."
        agentTitlePermissionRequest = "Permission requested"
        agentTitleNotification = "Notification"
        agentTitlePreCompact = "Context compaction"
        agentTitleStop = "Task complete"
        agentTitleBlocked = "Input required"
        agentTitleDone = "Task complete"
        agentTitleError = "Task error"
        agentReasonPermission = "Permission approval is required."
        agentReasonQuestion = "The agent is waiting for an answer."
        agentReasonAuth = "Authentication is required."
        agentReasonBlocked = "The agent is waiting for input or approval."
        agentReasonDone = "The agent task has completed."
        agentReasonError = "The agent encountered an error."
        workspaceHomeCd = "Snippets and host settings"
        addTabTitle = "Add Tab"
        addTabSubtitle = "Open a new terminal or SFTP browser tab"
        addTabCloseCd = "Close Add Tab"
        newTerminalTab = "New Terminal Tab"
        noHostsAddTabHint = "No hosts saved yet. Add a host on the ~/ home screen first."
        openSftpTab = "Open SFTP Tab"
        openSftpTabSubtitle = "Browse, edit, and preview files in a separate tab"
        openSnippetsHosts = "Open Snippets & Hosts"
        trashCd = "Tab trash target"
        trashReleaseToClose = "Release to close"
        trashDropToClose = "Drop here to close"
        trashHintRelease = "Release to close this tab"
        trashHintReorder = "Drop on a tab to reorder · trash to close · name box to rename"
        tabRenameTarget = "Drop here to rename"
        tabRenameRelease = "Release to rename this tab"
        tabRenameHintRelease = "Release to enter a new tab name"
        tabRenameDialogTitle = "Rename tab"
        tabRenameDialogDesc = "Enter the name shown on the tab. It stays until the tab is closed."
        tabRenamePlaceholder = "New tab name"
        snippetsTitle = "Snippets"
        snippetsSubtitle = "Tap once to open all linked terminals"
        addSnippet = "Add Snippet"
        snippetMenuCd = "Snippet menu"
        snippetTerminalsSummary = { n -> "$n terminal(s) · Open $n tab(s)" }
        deletedHost = "Deleted host"
        moreTerminals = { n -> "+ $n more terminal(s)" }
        launchAllHint = "Open all with one tap"
        newSnippetTitle = "New Snippet"
        editSnippetTitle = "Edit Snippet"
        snippetEditorSubtitle = "Configure terminals to open together"
        snippetNameLabel = "Snippet Name"
        snippetNamePlaceholder = "e.g., Morning Dev Setup"
        addTerminal = "Add Terminal"
        terminalIndex = { n -> "Terminal $n" }
        removeTerminalCd = "Remove terminal"
        hostLabel = "Host"
        selectHost = "Select Host"
        hostListCd = "Host list"
        tabTitleOptional = "Tab title (optional)"
        tabTitlePlaceholder = "e.g., Server Logs"
        startCommandOptional = "Startup command (optional)"
        startCommandHint = "The startup command is typed automatically after the shell opens. Including tmux enables touch gestures."
        terminalCountLabel = { n -> "$n terminal(s)" }
        errSnippetNameRequired = "Enter a snippet name."
        errSnippetItemRequired = "Add at least one terminal."
        errSnippetInvalidHost = "Select a valid host for every terminal."
        deleteSnippetTitle = "Delete Snippet"
        deleteSnippetMsg = { name -> "Delete snippet '$name'?\nHost settings and open terminals will remain." }
        msgRegisterHostFirst = "Add an SSH host first under Hosts."
        msgSnippetSaved = { name -> "Saved snippet '$name'." }
        msgSnippetUpdated = { name -> "Updated snippet '$name'." }
        msgSnippetDeleted = { name -> "Deleted snippet '$name'." }
        msgSnippetEmpty = "This snippet has no terminals. Edit it to add one."
        msgSnippetSkippedHosts = { n -> "Skipped $n terminal(s) referencing a deleted host." }
        msgNoLaunchableTerminal = "No launchable terminals. Register a host first."
        hostsTitle = "Hosts"
        hostsSubtitle = "Simple SSH & SFTP setup with password auth"
        addHost = "Add Host"
        editHostTitle = "Edit Host"
        hostEditorSubtitle = "Enter remote login (SSH) details."
        hostIpOrDomain = "Host IP or Domain"
        hostIpPlaceholder = "e.g., 192.168.0.10 or server.local"
        usernameLabel = "Username"
        usernamePlaceholder = "Remote account name"
        portLabel = "Port"
        passwordLabel = "Password (leave blank for tailscale up --ssh)"
        hidePasswordCd = "Hide password"
        showPasswordCd = "Show password"
        hostKeyPinnedLabel = "SSH host key fingerprint is pinned."
        resetKey = "Reset Key"
        deleteHostButton = "Delete Host"
        editHostCd = "Edit host"
        deleteHostCd = "Delete host"
        deleteHostTitle = "Delete Host"
        deleteHostMsg = { addr -> "Delete host '$addr'?\nSnippet items referencing this host will also be removed." }
        errHostRequired = "Enter a host IP or domain."
        errHostWhitespace = "Host address cannot contain spaces."
        errUsernameRequired = "Enter a username."
        errPortRange = "Port must be between 1 and 65535."
        msgHostAdded = "Host added."
        msgHostSaved = "Host saved."
        msgHostDeleted = { name -> "Deleted host '$name'." }
        msgHostAddressChangedPinReset = "Host address changed; stored SSH host key was reset and will be pinned on next connect."
        msgHostKeyCleared = "Stored host key cleared. The server key will be trusted on next connect."
        msgPasswordEncryptFailed = "Device keystore error: this host's password was saved blank. Other saved hosts' passwords were preserved."
        optionsAndPrivacyButton = "Options · User Guide · Privacy Policy"
        optionsAndPrivacyTitle = "Options · User Guide · Privacy Policy"
        optionsAndPrivacyCloseCd = "Close Options, User Guide & Privacy Policy"
        optionsSectionTitle = "Options"
        optionLanguageLabel = "Language"
        optionLanguageKo = "한국어"
        optionLanguageEn = "English"
        optionWakeLockLabel = "Background WakeLock Timeout"
        optionWakeLock1h = "1 hour (default)"
        optionWakeLockUnlimited = "Unlimited"
        optionWakeLockDesc = "If an SFTP transfer is estimated to take over 1 hour, the timeout extends automatically and resets when finished."
        guideSectionTitle = "User Guide"
        guideHomeHint = "The ~/ icon at the top left returns to the home screen for snippets and host settings."
        guideTabsHint = "Press and hold a tab and drag it onto the trash to close it, or onto the rename target to rename it."
        optionTmuxBridgeLabel = "tmux Notification Bridge (beta)"
        optionTmuxBridgeOff = "Off (default)"
        optionTmuxBridgeOn = "On"
        optionTmuxBridgeDesc = "When Off (default), no helper process is started on the remote server. Enable only if you need Antigravity (OSC 7501) alerts inside tmux."
        optionTmuxBridgeWarnTitle = "Enable tmux Notification Bridge (beta)"
        optionTmuxBridgeWarnMsg = "OSC 7501 notification sequences do not pass through tmux directly. To work around this, enabling this option runs a tmux pipe-pane helper process and a temporary FIFO on the remote server.\n\nDo you want to enable this option and allow the helper process to run on the remote server?"
        optionTmuxBridgeWarnConfirm = "Yes"
        privacySectionTitle = "Privacy Policy"
        privacyLoadFailed = "Failed to load privacy policy."
        connectingSsh = "Connecting SSH…"
        tofuNote = "First-time server host key fingerprints are saved securely (TOFU)."
        sshErrorTitle = { title -> "SSH connection issue for '$title'" }
        unknownError = "Unknown error"
        closeTab = "Close Tab"
        editHostHintInError = "Edit password or port in Hosts on the ~/ home screen."
        tmuxMenuCd = "tmux menu"
        fontSmallerCd = "Decrease font size"
        fontLargerCd = "Increase font size"
        keyboardCd = "Keyboard"
        oneShotModifier = { ctrl, alt ->
            buildString {
                append("One-shot: ")
                if (ctrl) append("Ctrl ")
                if (alt) append("Alt ")
                append("· next key only")
            }
        }
        emptyTerminalTitle = "No open terminals"
        emptyTerminalBody = "Tap a snippet card to open all linked\nterminals as tabs at once."
        goToSnippets = "Go to Snippets"
        terminalTextClipLabel = "Terminal text"
        toastCopiedTerminal = "Copied terminal text"
        toastClipboardEmpty = "Clipboard is empty"
        toastClipboardNoPasteText = "No text in clipboard to paste"
        shareTerminalTextTitle = "Share terminal text"
        actionCopy = "Copy"
        actionPaste = "Paste"
        actionSelectAll = "Select all"
        actionShare = "Share"
        selectionTitleEmpty = "Select text"
        selectionTitleCount = { n -> "$n chars selected" }
        hudPaneResize = { dir -> "Resize pane $dir" }
        hudPaneSelect = { dir -> "Select pane $dir" }
        unexpectedDisconnectMsg = { reason -> "$reason The tab is kept open. Retry or drag it to trash to close." }
        msgUnexpectedDisconnect = "SSH disconnected unexpectedly. Keeping the tab open."
        msgSessionExitedWithReason = { title, first -> "'$title' SSH closed and tab removed. $first" }
        msgSessionExited = { title, code -> "'$title' shell exited and tab closed." + if (code >= 0) " (exit $code)" else "" }
        msgAllTabsClosed = "Closed all tabs."
        msgTailscaleAuthRequired = "Tailscale SSH verification required. Approve in browser and retry."
        tmuxSheetSubtitle = "Touch controls"
        tmuxSheetDesc = "Tap a pane to focus, drag borders to resize · Prefix Ctrl+B"
        tmuxSheetIntro = "tmux commands: use Ctrl+B in the terminal or tap this list. To select or resize a pane, tap it or drag the divider."
        tmuxSectionPanes = "Windows & Panes"
        tmuxSectionBuffer = "Copy & Buffer"
        tmuxSectionSession = "Session & More"
        tmuxSplitRight = "Split horizontally"
        tmuxSplitDown = "Split vertically"
        tmuxNewWindow = "New window"
        tmuxRenameWindow = "Rename window"
        tmuxZoomPane = "Zoom pane"
        tmuxKillPane = "Close pane"
        tmuxKillWindow = "Close window"
        tmuxNextPane = "Next pane"
        tmuxLastPane = "Switch to last-used pane"
        tmuxSwapPrev = "Swap pane with previous position"
        tmuxSwapNext = "Swap pane with next position"
        tmuxRotatePanes = "Rotate pane positions"
        tmuxNextLayout = "Use next layout"
        tmuxBreakPane = "Break pane out into a new window"
        tmuxFindWindow = "Find window"
        tmuxPrevWindow = "Previous window"
        tmuxNextWindow = "Next window"
        tmuxLastWindow = "Last window"
        tmuxChooseTree = "Choose from tree"
        tmuxCopyMode = "Copy mode"
        tmuxCopyModeHint = "Scroll & select by touch"
        tmuxPasteBuffer = "Paste buffer"
        tmuxPasteBufferHint = "tmux buffer → current pane"
        tmuxListBuffers = "Choose from buffer list"
        tmuxDeleteBuffer = "Delete buffer"
        tmuxSessionList = "Session list"
        tmuxDetach = "Detach client"
        tmuxClock = "Show clock"
        tmuxShowMessages = "Show messages"
        tmuxListKeys = "List key bindings"
        tmuxCommandPrompt = "tmux command prompt"
        tmuxCommandPromptHint = "Command palette (:)"
        tmuxPrefixFootnote = "Menu actions send the tmux prefix (Ctrl+B) automatically. Use inside a tmux session."
        tmuxNeedConnected = "Connect SSH before using tmux controls."
        tmuxRenameDialogTitle = "Rename Window"
        tmuxRenameDialogDesc = "Enter a new tmux window name."
        tmuxRenameDialogPlaceholder = "e.g., logs"
        tmuxCommandDialogTitle = "tmux Command"
        tmuxCommandDialogDesc = "Sent to the tmux command prompt (:)."
        copyModeBadge = "Copy Mode"
        copyModeHint = "Drag the left pad to move, then tap [Toggle Select] → [Copy]"
        copyModeExit = "Exit (q)"
        copyModeCursorMove = "Move cursor"
        copyModeDrag = "Drag"
        copyModeToggleSelect = "Toggle Select"
        copyModeCopyAndExit = "Copy & Exit"
        copyModeCopiedMsg = "Saved to tmux copy buffer. Use [tmux → Paste buffer] to paste."
        copyModeSearch = "Search"
        copyModeLineStart = "Line start"
        copyModeLineEnd = "Line end"
        copyModeSearchDialogTitle = "Search in Copy Mode"
        copyModeSearchDialogDesc = "Enter text to search downward (tmux vi key table)."
        copyModeSearchPlaceholder = "Query"
        sftpHostSelect = "Select Host"
        sftpHostChangeCd = "Change host"
        sftpNoHostsTitle = "Manage files with SFTP"
        sftpNoHostsBody = "Connect to your remote server using the same host settings.\nMove, copy, delete, rename, copy paths, edit text,\nand preview images and videos."
        sftpRegisterHost = "Add Host"
        sftpConnectingDesc = "Signing in and listing the remote folder."
        sftpErrorTitle = "Could not connect SFTP"
        sftpReconnect = "Reconnect"
        sftpPreparingConnection = "Preparing SSH connection…"
        sftpEmptyFolder = "Empty folder"
        sftpEmptyFolderHint = "Use the toolbar buttons above to create folders or files."
        sftpParentFolderCd = "Parent folder"
        sftpSortCd = "Sort order"
        sftpSortNewest = "Newest modified"
        sftpSortOldest = "Oldest modified"
        sftpSortNameAsc = "Name A→Z"
        sftpSortNameDesc = "Name Z→A"
        sftpUploadCd = "Upload file"
        sftpNewFolderCd = "New folder"
        sftpNewFileCd = "New file"
        sftpRefreshCd = "Refresh"
        sftpPendingCopy = { name -> "Ready to copy '$name'" }
        sftpPendingMove = { name -> "Ready to move '$name'" }
        sftpPendingHint = "Navigate to destination folder and paste."
        sftpPasteHere = "Paste here"
        sftpCancelPendingCd = "Cancel copy/move"
        sftpDismissErrorCd = "Dismiss error"
        sftpFolderLabel = "Folder"
        sftpLinkBadge = "Link"
        sftpActionImageView = "View Image"
        sftpActionVideoPlay = "Play Video"
        sftpActionEdit = "Edit"
        sftpRowMenuCd = { name -> "Actions for $name" }
        sftpDownload = "Download"
        sftpRename = "Rename"
        sftpCopy = "Copy"
        sftpMove = "Move"
        sftpCopyPath = "Copy Path"
        sftpCancelTransferCd = "Cancel transfer and delete partial file"
        sftpNewFolderTitle = "New Folder"
        sftpNewFolderDesc = { path -> "Enter a folder name inside $path." }
        sftpNewFolderPlaceholder = "e.g., projects"
        sftpNewFileTitle = "New File"
        sftpNewFileDesc = "Creates an empty UTF-8 text file ready for editing."
        sftpNewFilePlaceholder = "e.g., notes.md or script.py"
        sftpRenameTitle = "Rename"
        sftpRenameDesc = { name -> "Enter a new name for '$name'." }
        sftpRenamePlaceholder = "New name"
        sftpDeleteTitle = "Delete Remote Item"
        sftpDeleteDirMsg = { name -> "Delete folder '$name' and all its contents? This cannot be undone." }
        sftpDeleteFileMsg = { name -> "Delete '$name'? This cannot be undone." }
        sftpNameValidationError = "Enter a valid name without '/'."
        sftpNoDateInfo = "No date"
        sftpClipPathLabel = "Remote file path"
        sftpMsgCopiedPath = { p -> "Copied path: $p" }
        sftpMsgCopyPathFailed = "Failed to copy path to clipboard."
        sftpMsgNotConnected = "Not connected to SFTP."
        sftpMsgBusy = "Another operation is in progress. Please wait."
        sftpMsgRenamed = "Renamed."
        sftpMsgDeleted = { name -> "Deleted '$name'." }
        sftpMsgFolderCreated = "Folder created."
        sftpMsgFileCreated = { name -> "Created '$name'." }
        sftpMsgFileExists = "An item with that name already exists."
        sftpMsgPendingSet = { name, isCopy -> "'$name' ready to ${if (isCopy) "copy" else "move"}. Go to target folder and paste." }
        sftpMsgOtherHostPaste = "Cannot paste an item from a different host."
        sftpMsgSameLocationPaste = "Already in the same folder. Choose another destination."
        sftpMsgSubfolderPaste = "Cannot copy or move a folder into itself."
        sftpMsgSourceMissing = "Source item not found. It may have been moved or changed."
        sftpMsgTargetExists = "An item with that name already exists in the target folder."
        sftpMsgPasteDone = { name, isCopy -> "${if (isCopy) "Copied" else "Moved"} '$name'." }
        sftpMsgUnsupportedFormat = "Unsupported preview format. Images, videos, and UTF-8 text files are supported."
        sftpMsgLoadingText = "Loading text…"
        sftpMsgDownloadingVideo = "Downloading video…"
        sftpMsgDownloadingImage = "Downloading image…"
        sftpMsgCancellingTransfer = "Cancelling transfer…"
        sftpMsgMediaCancelled = "Media download cancelled and cache deleted."
        sftpMsgDownloadCancelled = "Download cancelled and partial file deleted."
        sftpMsgUploading = { name -> "Uploading '$name'…" }
        sftpMsgUploaded = { name -> "Uploaded '$name'." }
        sftpMsgReadNameFailed = "Could not read selected file name."
        sftpMsgInvalidUploadName = "Invalid upload file name."
        sftpMsgCannotReadFile = "Cannot read the selected file."
        sftpMsgDownloadingFile = { name -> "Downloading '$name'…" }
        sftpMsgFolderDownloadUnsupported = "Folder download is not supported yet. Download files individually."
        sftpMsgCannotWriteDest = "Cannot write to the selected destination."
        sftpMsgDownloaded = { name -> "Downloaded '$name'." }
        sftpMsgSaveFailed = { reason -> "Could not save file: $reason" }
        sftpMsgBusyReadingDir = "Reading directory…"
        sftpMsgBusyRenaming = "Renaming…"
        sftpMsgBusyDeleting = "Deleting…"
        sftpMsgBusyCreatingFolder = "Creating folder…"
        sftpMsgBusyCreatingFile = "Creating file…"
        sftpMsgBusyCopying = "Copying…"
        sftpMsgBusyMoving = "Moving…"
        sftpMsgBusyReconnecting = "Reconnecting…"
        sftpMsgSaveDisconnected = "SFTP disconnected. Reopen the file before saving."
        sftpMsgInvalidName = "Invalid name."
        editorCloseCd = "Close editor"
        editorUndoCd = "Undo"
        editorRedoCd = "Redo"
        editorPreview = "Preview"
        editorUnsaved = "Unsaved changes"
        editorMarkdownBadge = "MARKDOWN"
        editorMarkdownHint = "Editing Markdown source. Tap [Preview] to render."
        editorSaveErrorPrefix = { msg -> "Save error: $msg" }
        editorStatusPython = "Python · UTF-8 · LF"
        editorStatusMarkdown = "Markdown · UTF-8 · LF"
        editorStatusCode = "Code · UTF-8 · LF"
        editorStatusText = "Text · UTF-8 · LF"
        editorCharLineCount = { chars, lines -> "$chars chars · $lines lines" }
        editorSaveChoiceTitle = "How would you like to save?"
        editorSaveChoiceDesc = { name -> "Overwrite '$name' on the server or save a new copy in the same folder." }
        editorOverwrite = "Overwrite current file"
        editorSaveAs = "Save as new file"
        editorSaveAsDesc = { name -> "Saves a new file in this folder. '$name' remains unchanged." }
        editorSaveAsPlaceholder = "New file name"
        editorSaveAsSameNameError = "Enter a different name. Use Overwrite for the same name."
        editorSaveAsConfirm = "Save with this name"
        editorDiscardTitle = "Unsaved Changes"
        editorDiscardMsg = { name -> "'$name' has unsaved changes.\nClosing now will discard them." }
        editorDiscardConfirm = "Discard"
        editorMsgSaved = { name -> "Saved '$name'." }
        editorMsgSavedAs = { name -> "Saved as '$name'." }
        editorMsgSaveFailed = { err -> "Save failed: $err" }
        editorClipLabel = "HANTER Editor"
        imageCloseCd = "Close image"
        imageLabel = "Image"
        imageZoomResetCd = "Reset zoom"
        imagePinchHint = "Pinch to zoom"
        imageLoading = "Loading image…"
        imageLoadErrorTitle = "Cannot display image"
        imageDecodeError = "Unsupported image format or corrupted file."
        imageDisplayError = { msg -> "Could not display image: $msg" }
        backToFileList = "Back to files"
        imageFooterHint = "Pinch to zoom/pan · Drag with one finger when zoomed"
        videoCloseCd = "Close video"
        videoSubtitle = "Video playback · Tap screen for playback controls"
        videoCacheLabel = "Temp cache playback"
        videoPreparing = "Preparing video…"
        videoPlayErrorTitle = "Cannot play video"
        videoCodecError = { w, e -> "Cannot play video. The codec may be unsupported or the file corrupted. (Error $w/$e)" }
        videoOpenError = { msg -> "Could not open video: $msg" }
        videoStartError = { msg -> "Could not start video: $msg" }
        videoUnsupportedDevice = "This video format or resolution is not supported by this device's decoder."
        errInvalidRemoteName = "File name cannot be empty, '.', '..', or contain '/'."
        errRemoteNameTooLong = "File name is too long."
        errBinaryFile = "This appears to be a binary file and cannot be opened in the text editor."
        errNotUtf8 = "Not a UTF-8 text file. The editor supports UTF-8 files."
        errTextTooLarge = { mb -> "File is too large. The editor supports text files up to $mb MB." }
        errSftpDisconnected = "SSH connection lost. Refresh to reconnect."
        errDownloadCancelled = "Download cancelled."
        errUploadExists = "A file with the same name already exists in the remote folder."
        errTailscaleCheck = { url -> "Tailscale SSH verification required. Approve in browser and retry.\n$url" }
        errHostKeyChanged = "Host key differs from the previous connection. Aborted to prevent MITM.\nIf the server key intentionally changed, reset it in Hosts and reconnect."
        errAuthFailed = "Authentication failed. Check username and password."
        errTimeout = "Connection timed out. Check address, port, and network."
        errConnectionRefused = "Connection refused. Ensure SSH service is running and the port is correct."
        errHostNotFound = "Host not found. Check IP/domain and network connection."
        errNetworkUnreachable = "Network unreachable. Check your Wi-Fi or VPN connection."
        errAlgoNegotiation = { raw -> "SSH algorithm negotiation failed. Check server sshd config.\n($raw)" }
        errSessionClosed = "SSH connection closed."
        errKeyExchange = { raw -> "SSH key exchange failed.\n($raw)" }
        errSshGeneric = { raw -> "SSH error: $raw" }
        errSftpNoSuchFile = "Remote file or folder does not exist."
        errSftpPermDenied = "Permission denied on remote server."
        errSftpFailure = "Remote operation failed. (SFTP_FAILURE)"
        errSftpUnsupported = "Remote operation is not supported."
        errSftpGeneric = { msg -> "SFTP error: $msg" }
        errSshSendFailed = { msg -> "Failed to send SSH input: $msg" }
    errSshUnexpectedDrop = "SSH disconnected unexpectedly without exit status. Check network and retry."
    errSshDroppedAfter = { request, elapsedMs -> "Last request sent: $request\nConnection closed ${elapsedMs}ms later." }
    errSshUnexpectedDropWithDetail = { msg -> "SSH disconnected unexpectedly. $msg Tab is kept open for retry." }
}

fun stringsFor(language: AppLanguage): AppStrings =
    if (language == AppLanguage.KO) KoreanStrings else EnglishStrings

object AppLocale {
    @Volatile
    var language: AppLanguage = resolveAppLanguage("")

    val strings: AppStrings
        get() = stringsFor(language)
}

val LocalStrings = staticCompositionLocalOf<AppStrings> { KoreanStrings }
