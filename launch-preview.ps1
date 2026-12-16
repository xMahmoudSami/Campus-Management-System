$ErrorActionPreference = 'Stop'

# Isolated desktop preview: the JavaFX client talks only to this temporary peer.
$projectRoot = Split-Path -Parent $MyInvocation.MyCommand.Path
$previewRoot = Join-Path $env:TEMP 'campus-gui-preview'
$classes = Join-Path $previewRoot 'classes'
New-Item -ItemType Directory -Force -Path $classes | Out-Null

$javaHome = Split-Path -Parent (Split-Path -Parent (Get-Command javac.exe).Source)
$java = Join-Path $javaHome 'bin\java.exe'
$javaw = Join-Path $javaHome 'bin\javaw.exe'
$javac = Join-Path $javaHome 'bin\javac.exe'
$jfxRoot = Join-Path $env:USERPROFILE '.m2\repository\org\openjfx'
$jfxJars = @(
    (Join-Path $jfxRoot 'javafx-base\21.0.6\javafx-base-21.0.6-win.jar'),
    (Join-Path $jfxRoot 'javafx-graphics\21.0.6\javafx-graphics-21.0.6-win.jar'),
    (Join-Path $jfxRoot 'javafx-controls\21.0.6\javafx-controls-21.0.6-win.jar'),
    (Join-Path $jfxRoot 'javafx-fxml\21.0.6\javafx-fxml-21.0.6-win.jar')
)
foreach ($jar in $jfxJars) {
    if (-not (Test-Path -LiteralPath $jar)) { throw "Required cached JavaFX jar is missing: $jar" }
}
$jfxClasspath = $jfxJars -join ';'

function Test-PreviewPort {
    $socket = [System.Net.Sockets.TcpClient]::new()
    try {
        $connect = $socket.BeginConnect('127.0.0.1', 5050, $null, $null)
        if (-not $connect.AsyncWaitHandle.WaitOne(1000)) { return $false }
        $socket.EndConnect($connect)
        return $true
    } catch {
        return $false
    } finally {
        $socket.Close()
    }
}

$sources = @(
    Get-ChildItem (Join-Path $projectRoot 'shared\src'), (Join-Path $projectRoot 'client\src') -Recurse -Filter '*.java' |
        ForEach-Object { $_.FullName }
)
& $javac --release 17 -cp $jfxClasspath -d $classes $sources
if ($LASTEXITCODE -ne 0) { throw "JavaFX preview compilation failed with exit code $LASTEXITCODE" }
Copy-Item -Path (Join-Path $projectRoot 'client\src\main\resources\*') -Destination $classes -Recurse -Force

$peerSource = @'
import com.university.shared.protocol.*;
import java.io.*;import java.net.*;import java.util.*;
public class PreviewPeer {
 static Map<String,Object> course(int id,String name,String desc,int cap,int count,int iid,String teacher,String dept){Map<String,Object> m=new LinkedHashMap<>();m.put("course_id",id);m.put("course_name",name);m.put("description",desc);m.put("capacity",cap);m.put("enrolled_count",count);m.put("seats_available",cap-count);m.put("available_seats",cap-count);m.put("instructor_id",iid);m.put("instructor_name",teacher);m.put("department",dept);return m;}
 static final List<Map<String,Object>> COURSES=List.of(course(11,"Data Structures","Trees, graphs, and algorithms",28,21,4,"Dr. Lina Haddad","Computer Science"),course(12,"Database Systems","Relational design and SQL",24,18,4,"Dr. Lina Haddad","Computer Science"),course(13,"Applied Mathematics","Models and methods",30,16,5,"Dr. Samir Nassar","Mathematics"));
 static Object answer(Request q,String[] username){Map<String,Object> p=q.payload();switch(q.action()){
 case LOGIN->{username[0]=Objects.toString(p.get("username"),"student").toLowerCase(Locale.ROOT);String role=username[0].contains("admin")?"ADMIN":username[0].contains("instructor")?"INSTRUCTOR":"STUDENT";int id=role.equals("ADMIN")?1:role.equals("INSTRUCTOR")?2:3;String name=role.equals("ADMIN")?"Preview Administrator":role.equals("INSTRUCTOR")?"Preview Instructor":"Preview Student";Map<String,Object> u=new LinkedHashMap<>();u.put("user_id",id);u.put("username",username[0]);u.put("full_name",name);u.put("email",username[0]+"@preview.example");u.put("role",role);if(role.equals("STUDENT")){u.put("student_id",31);u.put("student_department","Computer Science");u.put("academic_year",2);}if(role.equals("INSTRUCTOR"))u.put("instructor_id",4);return Response.ok("Preview sign in",Map.of("token","preview-"+username[0],"user",u));}
 case LOGOUT,UPDATE_PROFILE,REGISTER_COURSE,DROP_COURSE,UPDATE_GRADE,ADD_COURSE,UPDATE_COURSE,DELETE_COURSE->{return Response.ok("Preview action accepted",Map.of("preview",true));}
 case GET_PROFILE->{return Response.ok("Preview profile",Map.of("user_id",3,"username",username[0],"full_name","Preview Student","email","student@preview.example","role","STUDENT","student_id",31,"department","Computer Science","academic_year",2));}
 case GET_COURSES,GET_ASSIGNED_COURSES->{return Response.ok("Preview courses",COURSES);}
 case VIEW_GRADES->{return Response.ok("Preview grades",List.of(Map.of("course_id",11,"enrollment_id",81,"status","ACTIVE","course_name","Data Structures","instructor_name","Dr. Lina Haddad","enrollment_date","2026-09-01","grade","A-","remarks","Strong project work"),Map.of("course_id",12,"enrollment_id",82,"status","ACTIVE","course_name","Database Systems","instructor_name","Dr. Lina Haddad","enrollment_date","2026-09-03","grade","B+","remarks","Good progress")));}
 case GET_CLASS_LIST->{return Response.ok("Preview class list",List.of(Map.of("enrollment_id",81,"full_name","Preview Student One","email","one@preview.example","department","Computer Science","academic_year",2,"grade","A-","remarks","Strong project work"),Map.of("enrollment_id",83,"full_name","Preview Student Two","email","two@preview.example","department","Computer Science","academic_year",3,"grade","B","remarks","Steady progress")));}
 case MANAGE_USER->{String op=Objects.toString(p.get("operation"),"");if(op.equals("LIST_USERS"))return Response.ok("Preview people",List.of(Map.of("user_id",3,"full_name","Preview Student","username","student","email","student@preview.example","role","STUDENT","department","Computer Science","academic_year",2),Map.of("user_id",2,"full_name","Preview Instructor","username","instructor","email","instructor@preview.example","role","INSTRUCTOR","department","Computer Science")));if(op.equals("INSTRUCTORS"))return Response.ok("Preview instructors",List.of(Map.of("instructor_id",4,"full_name","Dr. Lina Haddad","department","Computer Science"),Map.of("instructor_id",5,"full_name","Dr. Samir Nassar","department","Mathematics")));return Response.ok("Preview account action",Map.of("preview",true));}
 case GET_REPORTS->{List<Map<String,Object>> rows=new ArrayList<>();for(Map<String,Object> c:COURSES){Map<String,Object> r=new LinkedHashMap<>();for(String k:List.of("course_name","capacity","enrolled_count","available_seats"))r.put(k,c.get(k));rows.add(r);}return Response.ok("Preview report",Map.of("students",42,"activeEnrollments",55,"courses",rows));}
 default->{return Response.error("Preview action not supported");}}
 }
 static void handle(Socket s){try(s;DataInputStream in=new DataInputStream(new BufferedInputStream(s.getInputStream()));DataOutputStream out=new DataOutputStream(new BufferedOutputStream(s.getOutputStream()))){String[] username={"student"};while(true){Request q=ProtocolCodec.read(in,Request.class);ProtocolCodec.write(out,(Response)answer(q,username));}}catch(EOFException ignored){}catch(Exception e){System.err.println("Preview peer: "+e);}}
 public static void main(String[] a)throws Exception{try(ServerSocket s=new ServerSocket(5050)){System.out.println("Temporary preview peer listening on 5050");while(true){Socket c=s.accept();Thread t=new Thread(()->handle(c),"preview-client");t.setDaemon(true);t.start();}}}
}
'@
$peerFile = Join-Path $previewRoot 'PreviewPeer.java'
[IO.File]::WriteAllText($peerFile, $peerSource, [Text.UTF8Encoding]::new($false))
& $javac --release 17 -cp ($classes + ';' + $jfxClasspath) -d $classes $peerFile
if ($LASTEXITCODE -ne 0) { throw "Preview peer compilation failed with exit code $LASTEXITCODE" }

if (Test-PreviewPort) { throw 'Port 5050 is already accepting connections; refusing to replace that service.' }

$peerStdout = Join-Path $previewRoot 'preview-peer.log'
$peerStderr = Join-Path $previewRoot 'preview-peer.err'
$peerArgs = @('-Duser.home=' + $env:USERPROFILE, '-cp', ('"' + $classes + ';' + $jfxClasspath + '"'), 'PreviewPeer')
$peer = Start-Process -FilePath $java -ArgumentList $peerArgs -WorkingDirectory $previewRoot -WindowStyle Hidden -RedirectStandardOutput $peerStdout -RedirectStandardError $peerStderr -PassThru
$peerDeadline = (Get-Date).AddSeconds(8)
while ((Get-Date) -lt $peerDeadline -and -not (Test-PreviewPort)) {
    $peer.Refresh()
    if ($peer.HasExited) { break }
    Start-Sleep -Milliseconds 250
}
$peer.Refresh()
if ($peer.HasExited -or -not (Test-PreviewPort)) {
    Write-Output 'PREVIEW PEER STDERR:'; if (Test-Path $peerStderr) { Get-Content -LiteralPath $peerStderr -Raw }
    Write-Output 'PREVIEW PEER STDOUT:'; if (Test-Path $peerStdout) { Get-Content -LiteralPath $peerStdout -Raw }
    if ($peer.HasExited) { throw "Preview peer exited with code $($peer.ExitCode)." }
    throw 'Preview peer did not begin listening on port 5050.'
}

$appStdout = Join-Path $previewRoot 'client.log'
$appStderr = Join-Path $previewRoot 'client.err'
# Invoke Java directly from PowerShell. Native argument binding preserves each
# variable as one argv element, including the JavaFX module path and -cp path
# when they contain spaces; do not rebuild this as a Start-Process string.
Write-Output "PREVIEW_PEER_PID=$($peer.Id)"
Write-Output 'PREVIEW_ACCOUNTS: student / instructor / admin (any password); sign out to switch roles.'
Write-Output 'Launching JavaFX. Full stdout and stderr are saved and printed if it exits.'
Push-Location $previewRoot
$previousErrorActionPreference = $ErrorActionPreference
try {
    # Windows PowerShell 5 converts native stderr lines into ErrorRecords.
    # Keep that behavior non-terminating so JavaFX warnings do not kill startup.
    $ErrorActionPreference = 'Continue'
    & $java "-Duser.home=$env:USERPROFILE" --module-path $jfxClasspath --add-modules 'javafx.controls,javafx.fxml' -cp $classes com.university.client.ClientApp 1> $appStdout 2> $appStderr
    $appExitCode = $LASTEXITCODE
} finally {
    $ErrorActionPreference = $previousErrorActionPreference
    Pop-Location
}
$appOutput = Get-Content -LiteralPath $appStdout -Raw -ErrorAction SilentlyContinue
$appError = Get-Content -LiteralPath $appStderr -Raw -ErrorAction SilentlyContinue
Write-Output "JAVAFX_EXIT_CODE=$appExitCode"
Write-Output 'COMPLETE JAVAFX STDOUT:'; Write-Output $appOutput
Write-Output 'COMPLETE JAVAFX STDERR:'; Write-Output $appError
if ($appExitCode -ne 0) { throw "JavaFX process exited with code $appExitCode." }
