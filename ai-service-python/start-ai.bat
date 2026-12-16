@echo off
setlocal
cd /d "%~dp0"

if not exist ".venv" (
    echo [INFO] Creating Python virtual environment...
    python -m venv .venv
    if errorlevel 1 (
        echo [ERROR] Python not found. Install Python 3.10+ first.
        pause
        exit /b 1
    )
)

call ".venv\Scripts\activate.bat"
python -c "import fastapi, sklearn, pandas, jieba, onnxruntime" >nul 2>nul
if errorlevel 1 (
    echo [INFO] Installing AI dependencies, please wait...
    python -m pip install -r requirements.txt -i https://pypi.tuna.tsinghua.edu.cn/simple
    if errorlevel 1 (
        echo [ERROR] Dependency installation failed.
        pause
        exit /b 1
    )
)

REM ---- pre-flight hints: model files decide the running engine ----
if exist "models\textcnn.onnx" (
    if exist "models\vocab.json" (
        echo [INFO] ONNX classifier found: models\textcnn.onnx + vocab.json
    ) else (
        echo [WARN] models\vocab.json missing - classifier falls back to rule-fallback.
    )
) else (
    echo [WARN] models\textcnn.onnx missing - classifier falls back to rule-fallback.
)
if exist "models\metrics.json" (
    echo [INFO] models\metrics.json found - metrics are served from the holdout evaluation.
) else (
    echo [INFO] models\metrics.json missing - metrics will be recomputed on the holdout set at startup.
)
if exist "models\importance.onnx" (
    echo [INFO] models\importance.onnx found - importance switches to MLP-ONNX.
) else (
    echo [INFO] models\importance.onnx missing - importance uses heuristic-rule, this is the default.
)
python -c "import onnxruntime" >nul 2>nul
if errorlevel 1 (
    echo [WARN] onnxruntime not installed - TextCNN cannot run, classifier falls back to rule-fallback.
)

echo ==================================================
echo  AI Service: http://localhost:8000/health
echo  Docs:       http://localhost:8000/docs
echo ==================================================
python -m uvicorn app:app --host 0.0.0.0 --port 8000
echo.
echo [INFO] AI service stopped.
pause
