# 检查 @Patch 注解里的 (owner, method, desc) 是否真实存在于 1.21.11 映射的 mojmap 侧。
# 用途：编译通过 ≠ 补丁有效。注解里的类名/方法名/描述符是纯字符串，编译期查不出来，
# 这里拿映射文件当"符号表"校对一遍，把 MISS 全部列出来。
#
# 用法：& E:\MC-Ports\tools\verify-patches.ps1 `
#          -MappingSrg E:\MC-Ports\tmp\mapping-1.21.11.srg `
#          -PatchDir E:\MC-Ports\OpenZen-1.21.11-NeoForge\src\main\java\shit\zen\patch
param(
    [Parameter(Mandatory = $true)][string]$MappingSrg,
    [Parameter(Mandatory = $true)][string]$PatchDir,
    [string]$Csv
)

$ErrorActionPreference = 'Stop'

# ---------- 载入映射 ----------
$byKey = [System.Collections.Generic.Dictionary[string, string]]::new()
$byNameDesc = [System.Collections.Generic.Dictionary[string, string]]::new()
$ambiguous = [System.Collections.Generic.HashSet[string]]::new()
$simpleToOwners = [System.Collections.Generic.Dictionary[string, object]]::new()

foreach ($line in [System.IO.File]::ReadLines($MappingSrg)) {
    if ($line.StartsWith('CL: ')) {
        $tok = $line.Split(' ')
        $full = $tok[2]
        $simple = $full.Substring($full.LastIndexOf('/') + 1)
        if (-not $simpleToOwners.ContainsKey($simple)) {
            $simpleToOwners[$simple] = [System.Collections.Generic.List[string]]::new()
        }
        $simpleToOwners[$simple].Add($full)
        continue
    }
    if (-not $line.StartsWith('MD: ')) { continue }
    $tok = $line.Split(' ')
    if ($tok.Length -lt 5) { continue }
    $mojFull = $tok[3]
    $mojDesc = $tok[4]
    $slash = $mojFull.LastIndexOf('/')
    if ($slash -lt 0) { continue }
    $owner = $mojFull.Substring(0, $slash)
    $name = $mojFull.Substring($slash + 1)
    $obfName = $tok[1].Substring($tok[1].LastIndexOf('/') + 1)
    $byKey[$owner + '/' + $name + $mojDesc] = $obfName

    $fb = $name + $mojDesc
    if ($byNameDesc.ContainsKey($fb)) {
        if ($byNameDesc[$fb] -ne $obfName) { $ambiguous.Add($fb) | Out-Null }
    } else {
        $byNameDesc[$fb] = $obfName
    }
}
Write-Host ("mapping: {0} method keys, {1} ambiguous name+desc" -f $byKey.Count, $ambiguous.Count)

# ---------- 注解扫描工具 ----------
function Find-AnnotationArgs([string]$text, [int]$openParen) {
    $depth = 0
    $i = $openParen
    for (; $i -lt $text.Length; $i++) {
        $c = $text[$i]
        if ($c -eq '(') { $depth++ }
        elseif ($c -eq ')') {
            $depth--
            if ($depth -eq 0) { break }
        }
    }
    return @{ args = $text.Substring($openParen + 1, $i - $openParen - 1); close = $i }
}

function Get-StrArg([string]$annArgs, [string]$name) {
    $m = [regex]::Match($annArgs, "\b$name\s*=\s*`"([^`"]*)`"")
    if ($m.Success) { return $m.Groups[1].Value }
    return $null
}

# ---------- 扫描 patch 源码 ----------
$annotationNames = @('Inject', 'Overwrite', 'Transform', 'WrapInvoke', 'ModifyLocals')
$rows = [System.Collections.Generic.List[object]]::new()

foreach ($f in (Get-ChildItem -LiteralPath $PatchDir -Recurse -Filter *.java -File)) {
    $raw = [System.IO.File]::ReadAllText($f.FullName)
    # 先把注释整段抹成空行，否则被注释掉的 @Inject/@Transform 也会被算进来
    $text = ($raw -replace '(?s)/\*.*?\*/', '') -replace '(?m)^\s*//.*$', ''
    $pm = [regex]::Match($text, '@Patch\(')
    if (-not $pm.Success) { continue }

    $openIdx = $pm.Index + $pm.Length - 1
    $patchArgs = Find-AnnotationArgs $text $openIdx
    $owners = $null
    $cls = Get-StrArg $patchArgs.args 'className'
    if ($cls) {
        $owners = @($cls.Replace('.', '/'))
    } else {
        $vm = [regex]::Match($patchArgs.args, '([A-Za-z0-9_.$]+)\.class')
        if ($vm.Success) {
            $simple = $vm.Groups[1].Value
            $names = @($simple)
            $lastDot = $simple.LastIndexOf('.')
            if ($lastDot -ge 0) {
                # Outer.Inner.class 在字节码里是 Outer$Inner
                $names += ($simple.Substring(0, $lastDot) + '$' + $simple.Substring($lastDot + 1))
            }
            $owners = [System.Collections.Generic.List[string]]::new()
            foreach ($n in $names) {
                if ($simpleToOwners.ContainsKey($n)) {
                    foreach ($o in $simpleToOwners[$n]) { $owners.Add($o) }
                }
            }
            if ($owners.Count -eq 0) { $owners = @('UNKNOWN:' + $simple) }
        }
    }

    foreach ($an in $annotationNames) {
        $needle = '@' + $an + '('
        $start = 0
        while ($true) {
            $idx = $text.IndexOf($needle, $start)
            if ($idx -lt 0) { break }
            $r = Find-AnnotationArgs $text ($idx + $needle.Length - 1)
            $start = $r.close + 1
            $a = $r.args
            $meth = Get-StrArg $a 'method'
            $desc = Get-StrArg $a 'desc'
            if ($null -eq $meth) { continue }
            if ($null -eq $desc) { $desc = '' }

            $status = 'NAME-ONLY'
            $obf = $null
            $ownerUsed = ''
            if ($desc -ne '') {
                $status = 'MISS'
                foreach ($o in $owners) {
                    if ($byKey.ContainsKey("$o/$meth$desc")) {
                        $status = 'EXACT'; $obf = $byKey["$o/$meth$desc"]; $ownerUsed = $o
                        break
                    }
                }
                if ($status -eq 'MISS') {
                    $fb = $meth + $desc
                    if ($ambiguous.Contains($fb)) { $status = 'AMBIGUOUS' }
                    elseif ($byNameDesc.ContainsKey($fb)) { $status = 'FALLBACK'; $obf = $byNameDesc[$fb] }
                    elseif ($owners.Count -eq 1) { $ownerUsed = $owners[0] }
                } elseif (-not $ownerUsed) {
                    $ownerUsed = $owners[0]
                }
            } else {
                $ownerUsed = if ($owners.Count -eq 1) { $owners[0] } else { '' }
            }

            $nonMc = $false
            if ($ownerUsed -and -not $ownerUsed.StartsWith('net/minecraft')) { $nonMc = $true }
            if (-not $ownerUsed) { $nonMc = $true }

            $rows.Add([pscustomobject]@{
                    File   = $f.Name
                    Kind   = $an
                    Owner  = if ($ownerUsed) { $ownerUsed } else { ($owners -join '|') }
                    Method = $meth
                    Desc   = $desc
                    Status = $status
                    Obf    = $obf
                    NonMc  = $nonMc
                })
        }
    }
}

$rows | Group-Object Status | Sort-Object Count -Descending | ForEach-Object { "{0,-10} {1}" -f $_.Name, $_.Count }
"total handlers: $($rows.Count)"

$miss = @($rows | Where-Object { $_.Status -in @('MISS', 'AMBIGUOUS') -and -not $_.NonMc })
if ($miss.Count -gt 0) {
    ""
    "==== 未命中（Minecraft 类） ===="
    $miss | ForEach-Object { "{0,-10} {1} {2}#{3}{4}" -f $_.Status, $_.File, $_.Owner, $_.Method, $_.Desc }
    if ($Csv) { $rows | Export-Csv -NoTypeInformation -Encoding utf8 -LiteralPath $Csv }
    exit 1
}
if ($Csv) { $rows | Export-Csv -NoTypeInformation -Encoding utf8 -LiteralPath $Csv; "csv -> $Csv" }
exit 0
