# 从 Mojang 官方 ProGuard 映射（obf -> mojmap）生成 SRG 格式映射文件。
# 输出方向与 Forge 的 joined.srg 一致：左侧 = 运行时名字（混淆/运行时侧），右侧 = mojmap 名字。
# Bootstrap.java 的解析器读取的正是这个方向：MD: <runtime> <runtimeDesc> <mojmapOwner/name> <mojDesc>
#
# 用法：& E:\MC-Ports\tools\gen-srg.ps1 -Mojmap E:\MC-Ports\mcdata\client-1.21.11.txt `
#          -Out E:\MC-Ports\OpenZen-1.21.11-NeoForge\src\main\resources\mapping.srg
param(
    [Parameter(Mandatory = $true)][string]$Mojmap,
    [Parameter(Mandatory = $true)][string]$Out
)

$ErrorActionPreference = 'Stop'
if (-not (Test-Path -LiteralPath $Mojmap)) { throw "mojmap not found: $Mojmap" }

$t0 = [DateTime]::UtcNow

# ---------- pass 1: 类名双向表 ----------
$namedToObf = [System.Collections.Generic.Dictionary[string, string]]::new()
$obfToNamed = [System.Collections.Generic.Dictionary[string, string]]::new()
$classPattern = [regex]'^(\S+) -> (\S+):$'
foreach ($line in [System.IO.File]::ReadLines($Mojmap)) {
    if ($line.Length -lt 3) { continue }
    if ([char]::IsWhiteSpace($line[0])) { continue }
    $m = $classPattern.Match($line)
    if ($m.Success) {
        $named = $m.Groups[1].Value.Replace('.', '/')
        $obf = $m.Groups[2].Value
        $namedToObf[$named] = $obf
        $obfToNamed[$obf] = $named
    }
}
Write-Host ("pass1: {0} classes ({1} ms)" -f $namedToObf.Count, ([DateTime]::UtcNow - $t0).TotalMilliseconds)

# 把 mojmap 的类型字面量（net.minecraft.client.Minecraft / int / java.util.List）转成混淆描述符片段
function Convert-TypeToObf([string]$t) {
    $t = $t.Trim()
    $dim = 0
    while ($t.EndsWith('[]')) { $t = $t.Substring(0, $t.Length - 2); $dim++ }
    $base = switch ($t) {
        'void' { 'V' } 'boolean' { 'Z' } 'byte' { 'B' } 'char' { 'C' } 'short' { 'S' }
        'int' { 'I' } 'long' { 'J' } 'float' { 'F' } 'double' { 'D' }
        default {
            $internal = $t.Replace('.', '/')
            $obf = $namedToObf[$internal]
            if (-not $obf) { $obf = $internal }   # 未混淆的类（第三方库）保持原名
            'L' + $obf + ';'
        }
    }
    return $base + ('[' * $dim)
}

# mojmap 的类型字面量 -> 描述符片段（类名替换成内部名，不动名字）
function Convert-TypeToMoj([string]$t) {
    $t = $t.Trim()
    $dim = 0
    while ($t.EndsWith('[]')) { $t = $t.Substring(0, $t.Length - 2); $dim++ }
    $base = switch ($t) {
        'void' { 'V' } 'boolean' { 'Z' } 'byte' { 'B' } 'char' { 'C' } 'short' { 'S' }
        'int' { 'I' } 'long' { 'J' } 'float' { 'F' } 'double' { 'D' }
        default { 'L' + $t.Replace('.', '/') + ';' }
    }
    return $base + ('[' * $dim)
}

# ---------- pass 2: 字段与方法 ----------
$classPattern2 = [regex]'^(\S+) -> (\S+):$'
$fieldPattern = [regex]'^\s+(\S+) (\S+) -> (\S+)$'
$methodPattern = [regex]'^\s+(?:\d+:\d+:)?(\S+) (\S+)\((.*?)\) -> (\S+)$'

$lines = 0
$clCount = 0; $fdCount = 0; $mdCount = 0
$skipped = 0

$writer = [System.IO.StreamWriter]::new($Out, $false, [System.Text.UTF8Encoding]::new($false))
$writer.NewLine = "`n"
try {
    $curNamed = $null; $curObf = $null
    foreach ($line in [System.IO.File]::ReadLines($Mojmap)) {
        if ($line.Length -lt 3) { continue }
        if ($line.StartsWith('#')) { continue }

        if (-not [char]::IsWhiteSpace($line[0])) {
            $m = $classPattern2.Match($line)
            if ($m.Success) {
                $curNamed = $m.Groups[1].Value.Replace('.', '/')
                $curObf = $m.Groups[2].Value
                $writer.WriteLine("CL: $curObf $curNamed")
                $clCount++
            } else {
                $curNamed = $null; $curObf = $null
            }
            continue
        }
        if (-not $curNamed) { continue }

        $mm = $methodPattern.Match($line)
        if ($mm.Success) {
            $retType = $mm.Groups[1].Value
            $methodName = $mm.Groups[2].Value
            $argList = $mm.Groups[3].Value
            $methodObf = $mm.Groups[4].Value

            $mojDescParams = ''
            $obfDescParams = ''
            if ($argList.Length -gt 0) {
                $types = $argList.Split(',')
                $mojParts = [System.Collections.Generic.List[string]]::new()
                $obfParts = [System.Collections.Generic.List[string]]::new()
                foreach ($t in $types) {
                    $tt = $t.Trim()
                    $mojParts.Add((Convert-TypeToMoj $tt))
                    $obfParts.Add((Convert-TypeToObf $tt))
                }
                $mojDescParams = ($mojParts -join '')
                $obfDescParams = ($obfParts -join '')
            }
            $mojDesc = "($mojDescParams)" + (Convert-TypeToMoj $retType)
            $obfDesc = "($obfDescParams)" + (Convert-TypeToObf $retType)

            $writer.WriteLine("MD: $curObf/$methodObf $obfDesc $curNamed/$methodName $mojDesc")
            $mdCount++
            continue
        }

        $fm = $fieldPattern.Match($line)
        if ($fm.Success) {
            $fieldObf = $fm.Groups[3].Value
            $fieldName = $fm.Groups[2].Value
            $writer.WriteLine("FD: $curObf/$fieldObf $curNamed/$fieldName")
            $fdCount++
            continue
        }

        $skipped++
    }
} finally {
    $writer.Dispose()
}

Write-Host ("done: CL={0} FD={1} MD={2} skipped={3} in {4} ms -> {5}" -f `
        $clCount, $fdCount, $mdCount, $skipped, ([DateTime]::UtcNow - $t0).TotalMilliseconds, $Out)
Write-Host ("size: {0:N1} MB" -f ((Get-Item -LiteralPath $Out).Length / 1MB))
