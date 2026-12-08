@echo off
setlocal

REM Cua so frontend goi lai chinh file nay voi tham so "frontend".
if /i "%~1"=="frontend" goto frontend

title Khoi dong FCentric

REM ====================================================
REM DAT FILE NAY TRONG THU MUC GOC ISP492-F-ORWMS
REM Ngang hang voi hai thu muc frontend va backend.
REM Co the tao shortcut ra Desktop de chay nhanh.
REM
REM TRUOC KHI CHAY:
REM 1. Dung frontend va backend cu bang Ctrl + C.
REM 2. Cap nhat code moi vao du an.
REM 3. Nhan dup file nay hoac shortcut tren Desktop.
REM ====================================================

REM %~dp0 la duong dan thu muc chua file BAT nay.
REM Kiem tra frontend truoc khi chay.
if not exist "%~dp0frontend\package.json" (
    echo LOI: Khong tim thay frontend\package.json.
    pause
    exit /b 1
)

REM Kiem tra Maven Wrapper cua backend.
if not exist "%~dp0backend\mvnw.cmd" (
    echo LOI: Khong tim thay backend\mvnw.cmd.
    pause
    exit /b 1
)

REM FRONTEND:
REM Build giao dien moi vao dist, sau do chay tren cong 5173.
REM Phan chay nam o nhan :frontend cuoi file (tu chay lai khi serve bi sap).
start "FCentric - Frontend" /D "%~dp0frontend" cmd /k ""%~f0" frontend"

REM BACKEND:
REM Xoa target cu (clean), dong goi JAR, bo qua ca bien dich lan chay test (test chi nam tren may nguoi viet), roi khoi dong Java.
REM clean de khong sot file .class cua lop da xoa khoi code (sot lop cu thi
REM Spring nap lop do va bao ClassNotFoundException luc khoi dong).
REM -Xms128m: dung luong heap ban dau 128 MB.
REM -Xmx512m: dung luong heap toi da 512 MB.
REM Neu ten file JAR thay doi, sua duong dan ben duoi.
start "FCentric - Backend" /D "%~dp0backend" cmd /k "call .\mvnw.cmd -Dmaven.test.skip=true clean package && java -Xms128m -Xmx512m -jar .\target\backend-0.0.1-SNAPSHOT.jar"

REM Hai cua so chay doc lap va giu hien thi log.
REM Giu chung mo trong khi web dang hoat dong.
endlocal
exit /b 0

REM ====================================================
REM FRONTEND: build mot lan, roi chay serve trong vong lap.
REM serve co the sap khi may quet do tep bat don dap (loi EMFILE
REM "too many open files"); vong lap cho 5 giay roi chay lai.
REM Muon dung han: Ctrl + C, hoi "Terminate batch job (Y/N)?" thi go Y.
REM --no-port-switching: cong 5173 dang ban thi bao loi va thu lai,
REM khong lang le chay sang cong khac (Cloudflare Tunnel chi tro 5173).
REM Moi lan sap ghi mot dong vao frontend-tu-chay-lai.log o thu muc goc.
REM ====================================================
:frontend
title FCentric - Frontend
cd /d "%~dp0frontend"
call npm run build
if errorlevel 1 (
    echo LOI: Build frontend that bai, khong chay serve.
    exit /b 1
)
set LAN_CHAY=0
:frontend_chay
set /a LAN_CHAY+=1
echo [%date% %time%] Chay serve lan %LAN_CHAY%
call serve -s dist -l 5173 --no-port-switching
set MA_THOAT=%errorlevel%
echo [%date% %time%] serve da dung (ma thoat %MA_THOAT%). Chay lai sau 5 giay...
>>"%~dp0frontend-tu-chay-lai.log" echo [%date% %time%] serve dung lan %LAN_CHAY%, ma thoat %MA_THOAT%
REM Cho 5 giay bang ping (timeout loi ngay khi cua so khong co ban phim,
REM lam vong lap chay lai lien tuc khong nghi).
ping -n 6 127.0.0.1 >nul
goto frontend_chay