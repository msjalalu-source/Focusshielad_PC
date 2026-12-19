# Focus Shield - বের হওয়ার গাইড (Recovery)

কখন লাগবে: অ্যাপ ঠিকমতো কাজ না করলে, বা সব সুরক্ষা খুলে ফেলতে হলে।

স্বাভাবিক পথ: অ্যাপে গিয়ে সুইচ বন্ধ করুন, ১০ ঘণ্টা অপেক্ষা করুন। নিচের গাইড শুধু জরুরি অবস্থার জন্য।

## ধাপ ১: PowerShell খুলুন

- স্টার্ট মেনুতে "PowerShell" লিখে খুঁজুন, তারপর খুলুন। অথবা Win+X চেপে "Windows PowerShell" বেছে নিন।
- Task Manager, Command Prompt, Run বক্স আর Settings বন্ধ থাকতে পারে। কিন্তু PowerShell বন্ধ হয় না।
- PowerShell কোনোভাবেই না খুললে Safe Mode: Shift চেপে ধরে Restart চাপুন, তারপর Troubleshoot > Advanced options > Startup Settings > Restart, তারপর 4 চাপুন। Safe Mode-এ Focus Shield চলে না, তাই সবকিছু সহজে খোলা যায়।

## ধাপ ২: এই কমান্ডগুলো PowerShell-এ একসাথে পেস্ট করুন

এই ক্রমেই চালাতে হবে। প্রথমে পাহারাদার বন্ধ হবে, তারপর অ্যাপ বন্ধ হবে, তারপর লক খুলবে।

    schtasks /delete /tn FocusShieldGuard /f
    reg delete "HKCU\Software\Microsoft\Windows\CurrentVersion\Run" /v FocusShield /f
    Stop-Process -Name FocusShield -Force -ErrorAction SilentlyContinue
    Start-Sleep -Seconds 2
    Stop-Process -Name FocusShield -Force -ErrorAction SilentlyContinue
    reg delete "HKCU\Software\Microsoft\Windows\CurrentVersion\Policies\System" /v DisableTaskMgr /f
    reg delete "HKCU\Software\Microsoft\Windows\CurrentVersion\Policies\System" /v DisableRegistryTools /f
    reg delete "HKCU\Software\Microsoft\Windows\CurrentVersion\Policies\Explorer" /v NoControlPanel /f
    reg delete "HKCU\Software\Microsoft\Windows\CurrentVersion\Policies\Explorer" /v NoRun /f
    reg delete "HKCU\Software\Policies\Microsoft\Windows\System" /v DisableCMD /f
    icacls "$env:LOCALAPPDATA\FocusShield" /remove:d $env:USERNAME /T /C /Q
    Get-ChildItem "HKCU:\Software\Microsoft\Windows\CurrentVersion\Uninstall" | Where-Object { $_.GetValue("DisplayName") -like "*FocusShield*" } | ForEach-Object { Remove-ItemProperty -Path $_.PSPath -Name NoRemove,NoModify,SystemComponent -ErrorAction SilentlyContinue }

কিছু লাইনে "ERROR: The system was unable to find the specified registry key or value" দেখালে ঘাবড়াবেন না। তার মানে ওই সুরক্ষা আগে থেকেই বন্ধ ছিল।

## ধাপ ৩: অ্যাপ মুছে ফেলুন (চাইলে)

1. Settings > Apps > Installed apps থেকে "FocusShield" আনইনস্টল করুন। (Settings না খুললে PowerShell-এ `control appwiz.cpl` লিখুন।)
2. সেভ করা ডেটা মুছতে PowerShell-এ চালান:

        Remove-Item "$env:APPDATA\FocusShield" -Recurse -Force -ErrorAction SilentlyContinue
        Remove-Item "$env:LOCALAPPDATA\FocusShield" -Recurse -Force -ErrorAction SilentlyContinue

## শুধু একটা টুল খুলতে চাইলে

ধাপ ২-এর প্রথম পাঁচ লাইন চালান (অ্যাপ বন্ধ করার জন্য), তারপর শুধু ওই টুলের `reg delete` লাইনটা চালান:

| টুল | লাইন |
|---|---|
| Task Manager | DisableTaskMgr |
| Registry Editor | DisableRegistryTools |
| Settings ও Control Panel | NoControlPanel |
| Run বক্স | NoRun |
| Command Prompt | DisableCMD |

অ্যাপ চালু থাকলে এবং সুইচ অন থাকলে ২০ সেকেন্ডের মধ্যে লক আবার বসে যায়। তাই আগে অ্যাপ বন্ধ করতে হবে।

## কোথায় কী থাকে

- অ্যাপ: `%LOCALAPPDATA%\FocusShield\FocusShield.exe`
- সেভ করা ডেটা: `%APPDATA%\FocusShield\state.json` (ব্যাকআপ: `%LOCALAPPDATA%\FocusShield\state.bak`)
- পাহারাদার টাস্ক: `FocusShieldGuard` (প্রতি মিনিটে চালু করে)
