@echo off
set APP_HOME=%~dp0
if exist "%APP_HOME%gradle\wrapper\gradle-wrapper.jar" (
    java -Xmx2048m -jar "%APP_HOME%gradle\wrapper\gradle-wrapper.jar" %*
) else (
    where gradle >nul 2>nul
    if %errorlevel%==0 (
        gradle %*
    ) else (
        echo gradle-wrapper.jar not found. Open project in Android Studio or run 'gradle wrapper'.
        exit /b 1
    )
)
