; Installateur de Socle : pour l'utilisateur seulement, sans droits d'administrateur.
Unicode true
ManifestDPIAware true
!include MUI2.nsh
!include x64.nsh
!include WinVer.nsh

Name "Socle"
OutFile "${OUT}"
InstallDir "$LOCALAPPDATA\Programs\Socle"
RequestExecutionLevel user
SetCompressor /SOLID lzma
BrandingText "Socle ${VERSION}"
VIProductVersion "${VERSION}.0.0"
VIAddVersionKey "ProductName" "Socle"
VIAddVersionKey "FileDescription" "Socle Setup"
VIAddVersionKey "FileVersion" "${VERSION}"
VIAddVersionKey "LegalCopyright" "for4ng3l69-cell"

!define MUI_ICON "${ICO}"
!define MUI_UNICON "${ICO}"
!define MUI_FINISHPAGE_RUN "$INSTDIR\Socle.exe"
!insertmacro MUI_PAGE_INSTFILES
!insertmacro MUI_PAGE_FINISH
!insertmacro MUI_UNPAGE_CONFIRM
!insertmacro MUI_UNPAGE_INSTFILES
!insertmacro MUI_LANGUAGE "English"
!insertmacro MUI_LANGUAGE "French"

LangString OLD ${LANG_ENGLISH} "Socle needs 64-bit Windows 10 or later."
LangString OLD ${LANG_FRENCH} "Socle a besoin de Windows 10 ou plus récent, en 64 bits."
LangString RUNNING ${LANG_ENGLISH} "Close Socle, then click Retry."
LangString RUNNING ${LANG_FRENCH} "Ferme Socle, puis clique sur Réessayer."

!define KEY "Software\Microsoft\Windows\CurrentVersion\Uninstall\Socle"

; L'appli garde un verrou tant qu'elle est ouverte.
!macro CLOSED
  again:
  System::Call 'kernel32::OpenMutexW(i 0x100000, i 0, w "Local\app.socle") p .r0'
  ${If} $0 P<> 0
    System::Call 'kernel32::CloseHandle(p r0)'
    MessageBox MB_RETRYCANCEL|MB_ICONINFORMATION "$(RUNNING)" /SD IDCANCEL IDRETRY again
    Abort
  ${EndIf}
!macroend

Function .onInit
  ${IfNot} ${RunningX64}
  ${OrIfNot} ${AtLeastWin10}
    MessageBox MB_ICONSTOP "$(OLD)" /SD IDOK
    Abort
  ${EndIf}
  !insertmacro CLOSED
FunctionEnd

Function un.onInit
  !insertmacro CLOSED
FunctionEnd

Section
  ; Dossiers propres à l'appli : on repart de fichiers neufs à chaque version.
  RMDir /r "$INSTDIR\runtime"
  RMDir /r "$INSTDIR\app"
  SetOutPath "$INSTDIR"
  File /r "${SRC}\*.*"
  ; Prépare les classes de Java pour que l'appli s'ouvre plus vite. Sans effet si ça échoue.
  nsExec::Exec '"$INSTDIR\runtime\bin\java.exe" -XX:+UseSerialGC -Xshare:dump'
  Pop $0
  WriteUninstaller "$INSTDIR\Uninstall.exe"
  CreateShortcut "$SMPROGRAMS\Socle.lnk" "$INSTDIR\Socle.exe"
  CreateShortcut "$DESKTOP\Socle.lnk" "$INSTDIR\Socle.exe"
  WriteRegStr HKCU "${KEY}" "DisplayName" "Socle"
  WriteRegStr HKCU "${KEY}" "DisplayVersion" "${VERSION}"
  WriteRegStr HKCU "${KEY}" "DisplayIcon" "$INSTDIR\Socle.exe"
  WriteRegStr HKCU "${KEY}" "Publisher" "for4ng3l69-cell"
  WriteRegStr HKCU "${KEY}" "URLInfoAbout" "https://github.com/for4ng3l69-cell/socle"
  WriteRegStr HKCU "${KEY}" "UninstallString" '"$INSTDIR\Uninstall.exe"'
  WriteRegStr HKCU "${KEY}" "QuietUninstallString" '"$INSTDIR\Uninstall.exe" /S'
  WriteRegDWORD HKCU "${KEY}" "NoModify" 1
  WriteRegDWORD HKCU "${KEY}" "NoRepair" 1
  SectionGetSize 0 $0
  WriteRegDWORD HKCU "${KEY}" "EstimatedSize" $0
SectionEnd

Section Uninstall
  ; Les ROM téléchargées et les réglages restent.
  RMDir /r "$INSTDIR\runtime"
  RMDir /r "$INSTDIR\app"
  Delete "$INSTDIR\Socle.exe"
  Delete "$INSTDIR\Uninstall.exe"
  RMDir "$INSTDIR"
  Delete "$SMPROGRAMS\Socle.lnk"
  Delete "$DESKTOP\Socle.lnk"
  DeleteRegKey HKCU "${KEY}"
SectionEnd
