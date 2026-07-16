# PreToolUse hook: block bulk git staging (git add -A / --all / . / *)
$j = [Console]::In.ReadToEnd() | ConvertFrom-Json
$c = [string]$j.tool_input.command
if ($c -match 'git\s+add\s+(\S+\s+)*?(-A|--all|\./?|\*)([\s"&;|)]|$)') {
    [Console]::Out.Write('{"hookSpecificOutput":{"hookEventName":"PreToolUse","permissionDecision":"deny","permissionDecisionReason":"git add -A / --all / . / * are blocked in this project. Stage files by explicit path."}}')
}
