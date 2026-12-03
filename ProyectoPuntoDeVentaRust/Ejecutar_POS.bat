@echo off
setlocal
if exist "D:\rust\.cargo" set "CARGO_HOME=D:\rust\.cargo"
if exist "D:\rust\.rustup" set "RUSTUP_HOME=D:\rust\.rustup"
if exist "D:\rust\target" set "CARGO_TARGET_DIR=D:\rust\target"
if exist "D:\rust\.cargo\bin" set "PATH=D:\rust\.cargo\bin;D:\mingw64\bin;%PATH%"
cd /d "%~dp0"
cargo run -- %*
