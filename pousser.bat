@echo off
rem ===========================================================================
rem  Envoi des modifications vers GitHub, en un double-clic.
rem
rem  Le message de commit est lu dans le fichier .gitmessage, ecrit a chaque
rem  livraison. Ce fichier est ignore par git : il ne part pas dans le depot.
rem
rem  Le verrou .git\index.lock est retire au passage. Il arrive qu'un outil
rem  exterieur le laisse derriere lui, et il bloque alors tout "git add" avec
rem  "Unable to create index.lock: File exists".
rem ===========================================================================

setlocal
cd /d "%~dp0"

if exist ".git\index.lock" (
    echo Verrou git resteant : je le retire.
    del /q ".git\index.lock"
)

if not exist ".gitmessage" goto sansmessage

echo.
echo --- Message de commit -----------------------------------------------
type ".gitmessage"
echo ---------------------------------------------------------------------
echo.

git add -A
if errorlevel 1 goto echec

git commit -F ".gitmessage"
if errorlevel 1 goto rien

git push
if errorlevel 1 goto echec

echo.
echo === Pousse sur GitHub. Le deploiement Render demarre tout seul. ===
pause
exit /b 0

:sansmessage
echo.
echo === Aucun fichier .gitmessage ===
echo Il est ecrit a chaque livraison. S'il manque, demandez-le,
echo ou commitez a la main avec la commande habituelle.
pause
exit /b 1

:rien
echo.
echo === Rien a commiter : le depot est deja a jour. ===
pause
exit /b 0

:echec
echo.
echo === Echec. Lisez le message ci-dessus avant de recommencer. ===
pause
exit /b 1
