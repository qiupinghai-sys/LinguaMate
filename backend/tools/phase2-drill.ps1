# PowerShell 7. Only creates new, randomly named local rehearsal schemas.
param([string]$MySqlBin='C:\Program Files\MySQL\MySQL Server 8.0\bin')
$ErrorActionPreference='Stop'
$root=(Resolve-Path "$PSScriptRoot/../..").Path
$jar=Join-Path $root 'backend/target/linguamate-0.1.0-SNAPSHOT.jar'
$prefix='lm_drill_'+[guid]::NewGuid().ToString('N').Substring(0,10)
$dir=New-Item -ItemType Directory -Path "$root/.local/$prefix"
$mysql="$MySqlBin/mysql.exe"
$login=@('--host=127.0.0.1','--port=3306',"--user=$env:TEST_DB_USER",'--default-character-set=utf8mb4')
if(!$env:TEST_DB_USER -or !(Test-Path $jar)){throw 'Set TEST_DB_USER, TEST_DB_PASSWORD and build the jar first.'}
$oldPassword=$env:MYSQL_PWD
$env:MYSQL_PWD=$env:TEST_DB_PASSWORD
function Invoke-DrillSql([string]$name,[string]$query){
    if($name -notin @($prefix,"${prefix}_restore","${prefix}_empty")){throw 'Unexpected schema'}
    & $mysql @login -BN --database=$name -e $query
    if($LASTEXITCODE){throw "SQL failed $name"}
}
function Invoke-DrillMigration([string]$name,[int]$target,[string]$book){
    $timer=[Diagnostics.Stopwatch]::StartNew()
    $log="$dir/$name-$target-$book.log"
    & java -jar $jar --spring.main.web-application-type=none --spring.profiles.active=test "--spring.datasource.url=jdbc:mysql://127.0.0.1:3306/$name" "--spring.datasource.username=$env:TEST_DB_USER" "--spring.flyway.target=$target" "--catalog.file=$root/content/$book.json" "--catalog.publish=true" *> $log
    if($LASTEXITCODE){throw "Migration failed. See $log"}
    Write-Host "$name V$target $book $($timer.ElapsedMilliseconds)ms"
}
function Get-DrillStats([string]$name){
    Invoke-DrillSql $name @'
SET time_zone='+00:00';
SELECT (SELECT COUNT(*) FROM users),(SELECT COUNT(*) FROM course_versions),
 (SELECT COUNT(*) FROM exercise_sessions),(SELECT COUNT(*) FROM exercise_attempts),
 (SELECT COUNT(*) FROM conversations),(SELECT COUNT(*) FROM error_records),
 (SELECT completed_at FROM learning_records WHERE id=1),
 (SELECT answer_text FROM exercise_attempts WHERE id=1),
 (SELECT attempt_id FROM error_records WHERE id=1),
 (SELECT answer_text FROM exercise_answer_history LIMIT 1);
'@
}
$oldSpring=$env:SPRING_DATASOURCE_PASSWORD
$env:SPRING_DATASOURCE_PASSWORD=$env:TEST_DB_PASSWORD
try {
    foreach($name in @($prefix,"${prefix}_empty","${prefix}_restore")){
        & $mysql @login -e "CREATE DATABASE $name CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_as_cs"
        if($LASTEXITCODE){throw 'Could not create isolated schema'}
    }
    Invoke-DrillMigration "${prefix}_empty" 7 n5
    Invoke-DrillMigration $prefix 6 n5
    Invoke-DrillMigration $prefix 6 starter
    Invoke-DrillSql $prefix @'
SET time_zone='+00:00';
INSERT INTO users(id,email,password_hash,status) VALUES(1,'drill@example.invalid','unused','ACTIVE');
INSERT INTO learning_records(id,user_id,course_id,status,last_studied_at,completed_at)
 SELECT 1,1,id,'COMPLETED','2026-01-01','2026-01-01 00:01:02.123' FROM grammar_courses WHERE code='n5-tai';
INSERT INTO exercise_sessions(user_id,version_id,request_id,status,question_count)
 SELECT 1,v.id,c.code,'IN_PROGRESS',COUNT(*) FROM grammar_exercises e JOIN course_versions v ON v.id=e.version_id
 JOIN grammar_courses c ON v.course_id=c.id WHERE c.code IN ('n5-tai','starter-13') GROUP BY v.id,c.code;
INSERT INTO exercise_attempts(session_id,user_id,version_id,exercise_id,position_no,question_snapshot,status)
 SELECT s.id,1,s.version_id,e.id,e.position_no,JSON_OBJECT('kind',kind,'prompt',prompt_text,'options',options_json,
 'answers',answer_key,'gradingMode',grading_mode,'rubric',rubric,'explanation',explanation),'UNANSWERED'
 FROM exercise_sessions s JOIN grammar_exercises e ON e.version_id=s.version_id ORDER BY s.id,e.position_no;
UPDATE exercise_attempts SET request_id='r2',status='GRADED',submitted_at=NOW(),graded_at=NOW(),answer_text='B',feedback=JSON_OBJECT('correct',false) WHERE id=1;
INSERT INTO exercise_answer_history(attempt_id,user_id,request_id,answer_text,submitted_at) VALUES(1,1,'r1','A',NOW());
INSERT INTO error_records(id,user_id,error_no,kind,original_text,corrected_text,explanation,occurred_at,attempt_id) VALUES(1,1,1,'GRAMMAR','A','B','fixture',NOW(),1);
INSERT INTO conversations(user_id,scenario_id,scenario_snapshot,jlpt_level,request_id,status) SELECT 1,id,'{}','N5','d','ACTIVE' FROM conversation_scenarios LIMIT 1;
'@
    $before=Get-DrillStats $prefix
    Write-Host "Before $before"
    $dump="$dir/v6.sql"
    & "$MySqlBin/mysqldump.exe" @login --single-transaction --no-tablespaces --set-gtid-purged=OFF --skip-add-drop-table "--result-file=$dump" $prefix
    if($LASTEXITCODE){throw 'Backup failed'}
    Invoke-DrillMigration $prefix 7 starter
    $after=Get-DrillStats $prefix
    Write-Host "After $after"
    if($after -ne $before){throw 'Data drift'}
    $timer=[Diagnostics.Stopwatch]::StartNew()
    Invoke-DrillSql "${prefix}_restore" ("source "+$dump.Replace('\','/'))
    $restored=Get-DrillStats "${prefix}_restore"
    Write-Host "Restored $restored $($timer.ElapsedMilliseconds)ms"
    if($restored -ne $before){throw 'Restore drift'}
    if((Invoke-DrillSql "${prefix}_restore" "SELECT MAX(CAST(version AS UNSIGNED)) FROM flyway_schema_history") -ne 6){throw 'Restore version mismatch'}
    Write-Host "PASS $dir"
} finally {
    $env:MYSQL_PWD=$oldPassword
    $env:SPRING_DATASOURCE_PASSWORD=$oldSpring
}
