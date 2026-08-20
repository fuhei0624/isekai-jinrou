@REM ----------------------------------------------------------------------------
@REM Licensed to the Apache Software Foundation (ASF) under one
@REM or more contributor license agreements.  See the NOTICE file
@REM distributed with this work for additional information
@REM regarding copyright ownership.  The ASF licenses this file
@REM to you under the Apache License, Version 2.0 (the
@REM "License"); you may not use this file except in compliance
@REM with the License.  You may obtain a copy of the License at
@REM
@REM    https://www.apache.org/licenses/LICENSE-2.0
@REM
@REM Unless required by applicable law or agreed to in writing,
@REM software distributed under the License is distributed on an
@REM "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
@REM KIND, either express or implied.  See the License for the
@REM specific language governing permissions and limitations
@REM under the License.
@REM ----------------------------------------------------------------------------

@REM ----------------------------------------------------------------------------
@REM Apache Maven Wrapper startup batch script, version 3.3.2
@REM
@REM This script downloads and runs Maven automatically.
@REM ----------------------------------------------------------------------------

@echo off
@setlocal

set ERROR_CODE=0

@REM To isolate internal variables from possible post scripts, we use another setlocal
@setlocal

@REM ==== START VALIDATION ====
if not "%JAVA_HOME%"=="" goto OkJHome

for %%i in (java.exe) do set "JAVACMD=%%~$PATH:i"
if not "%JAVACMD%"=="" goto OkJHome

echo.
echo Error: JAVA_HOME not found in your environment. >&2
echo Please set the JAVA_HOME variable in your environment to match the >&2
echo location of your Java installation. >&2
echo.
goto error

:OkJHome
if not "%JAVA_HOME%"=="" (
    if exist "%JAVA_HOME%\bin\java.exe" goto init
    echo.
    echo Error: JAVA_HOME is set to an invalid directory. >&2
    echo JAVA_HOME = "%JAVA_HOME%" >&2
    echo Please set the JAVA_HOME variable in your environment to match the >&2
    echo location of your Java installation. >&2
    echo.
    goto error
)

:init

set MAVEN_PROJECTBASEDIR=%MAVEN_BASEDIR%
IF NOT "%MAVEN_PROJECTBASEDIR%"=="" goto endDetectBaseDir

set EXEC_DIR=%CD%
set WDIR=%EXEC_DIR%
:findBaseDir
IF EXIST "%WDIR%"\.mvn goto baseDirFound
cd ..
IF "%WDIR%"=="%CD%" goto baseDirNotFound
set WDIR=%CD%
goto findBaseDir

:baseDirFound
set MAVEN_PROJECTBASEDIR=%WDIR%
cd "%EXEC_DIR%"
goto endDetectBaseDir

:baseDirNotFound
set MAVEN_PROJECTBASEDIR=%EXEC_DIR%
cd "%EXEC_DIR%"

:endDetectBaseDir

IF NOT EXIST "%MAVEN_PROJECTBASEDIR%\.mvn\wrapper\maven-wrapper.properties" (
    echo Error: Maven wrapper properties file not found. >&2
    echo Please ensure the file .mvn/wrapper/maven-wrapper.properties exists. >&2
    goto error
)

@REM Read distributionUrl from properties file
set "MAVEN_DISTRIBUTION_URL="
for /f "usebackq tokens=1,* delims==" %%A in ("%MAVEN_PROJECTBASEDIR%\.mvn\wrapper\maven-wrapper.properties") do (
    if "%%A"=="distributionUrl" set "MAVEN_DISTRIBUTION_URL=%%B"
)

if "%MAVEN_DISTRIBUTION_URL%"=="" (
    echo Error: distributionUrl not found in maven-wrapper.properties. >&2
    goto error
)


@REM Determine Maven home directory
set "MAVEN_HOME=%USERPROFILE%\.m2\wrapper\dists\apache-maven-3.9.9-bin"

if exist "%MAVEN_HOME%\bin\mvn.cmd" goto runMaven

@REM Download and extract Maven
echo Downloading Maven from %MAVEN_DISTRIBUTION_URL% ...
echo This may take a few minutes on first run.

set "MAVEN_ZIP=%TEMP%\maven-wrapper.zip"
set "MAVEN_EXTRACT_DIR=%TEMP%\maven-wrapper-extract"

if exist "%MAVEN_EXTRACT_DIR%" rmdir /s /q "%MAVEN_EXTRACT_DIR%"
mkdir "%MAVEN_EXTRACT_DIR%"

powershell -Command "&{[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12; Invoke-WebRequest -Uri '%MAVEN_DISTRIBUTION_URL%' -OutFile '%MAVEN_ZIP%'}"
if ERRORLEVEL 1 (
    echo Error: Failed to download Maven. >&2
    goto error
)

powershell -Command "&{Expand-Archive -Path '%MAVEN_ZIP%' -DestinationPath '%MAVEN_EXTRACT_DIR%' -Force}"
if ERRORLEVEL 1 (
    echo Error: Failed to extract Maven. >&2
    goto error
)

@REM Find the extracted Maven directory
for /d %%D in ("%MAVEN_EXTRACT_DIR%\*") do (
    set "MAVEN_HOME=%%D"
)

if not exist "%MAVEN_HOME%\bin\mvn.cmd" (
    echo Error: Maven installation not found after extraction. >&2
    goto error
)

@REM Cache Maven for future runs
if not exist "%USERPROFILE%\.m2\wrapper\dists" mkdir "%USERPROFILE%\.m2\wrapper\dists"
xcopy /s /e /y /q "%MAVEN_HOME%" "%USERPROFILE%\.m2\wrapper\dists\apache-maven-3.9.9-bin\" >nul 2>&1
set "MAVEN_HOME=%USERPROFILE%\.m2\wrapper\dists\apache-maven-3.9.9-bin"

:runMaven
echo Using Maven from: %MAVEN_HOME%
echo.

@REM Execute Maven
call "%MAVEN_HOME%\bin\mvn.cmd" %*
if ERRORLEVEL 1 goto error
goto end

:error
set ERROR_CODE=1

:end
@endlocal & set ERROR_CODE=%ERROR_CODE%

if not "%MAVEN_SKIP_RC%"=="" goto skipRcPost
@REM check for post script, once with legacy .bat ending and once with .cmd ending
if exist "%USERPROFILE%\mavenrc_post.bat" call "%USERPROFILE%\mavenrc_post.bat"
if exist "%USERPROFILE%\mavenrc_post.cmd" call "%USERPROFILE%\mavenrc_post.cmd"
:skipRcPost

@REM pause the script if MAVEN_BATCH_PAUSE is set to 'on'
if "%MAVEN_BATCH_PAUSE%"=="on" pause

if "%MAVEN_TERMINATE_CMD%"=="on" exit %ERROR_CODE%

cmd /C exit /B %ERROR_CODE%
