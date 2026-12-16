@echo off
setlocal
cd /d "%~dp0"
echo ==================================================
echo  Campus Notify Backend - DEV mode (H2, no MySQL)
echo  Health: http://localhost:8080/api/health
echo  Stop:   Ctrl + C
echo ==================================================
echo [INFO] dev profile: H2 file DB in .\data, Hibernate creates tables automatically.
echo [INFO] MySQL mode instead: run sql\init.sql first (ddl-auto is none, no auto DDL),
echo        and set DB_HOST DB_PORT DB_NAME DB_USERNAME DB_PASSWORD JWT_SECRET env vars.
echo [INFO] Demo accounts admin/publisher/student/student2/student3 need demo init;
echo        dev profile defaults it to true, MySQL mode needs DEMO_INIT_DATA=true.
echo.
call mvnw.cmd -q spring-boot:run -Dspring-boot.run.profiles=dev
echo.
echo [INFO] Backend stopped.
pause
