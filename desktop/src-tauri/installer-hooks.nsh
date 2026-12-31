
!macro NSIS_HOOK_POSTINSTALL
  ${IfNot} ${Silent}
    DetailPrint "$(CheckFirewall)"
    ExecWait '"$INSTDIR\${MAINBINARYNAME}.exe" --firewall allow' $0
  ${EndIf}
!macroend

