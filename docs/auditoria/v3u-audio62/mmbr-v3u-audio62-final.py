#!/usr/bin/env python3
"""V3U offline audio validation. No build, install, source change, clear or push."""
import argparse,base64,hashlib,json,os,re,shlex,shutil,subprocess,sys,time,zipfile
from pathlib import Path
P='br.com.mundomagia.app'; T=P+'.test'; RUNNER=T+'/androidx.test.runner.AndroidJUnitRunner'
CASE=P+'.PrivateSpellAudioMaterialTest#all62ApprovedRecordingsFollowValidatedLocalGestureExactlyOnceOffline'
APK='9bb79685a4172fdbd4c9651e6bde32453b4a7de667995780bc121e35142e6e19'
LIB='826d0e9a739fbd41f42b28ffa0698001e1d6b93c63b750737e1ed5b7dfd9829b'
SPEECH_SHA='0254792c89f02a7ccc5c6fa80cbc281ed6dbda93b1b4abfc8fe35f600633b1f8'
R=Path.home()/'mundo-magia-restauracao';D=Path('/sdcard/Download');E=D/'MMBR-V3U-Evidencias'
SRC=R/'app/src/androidTest/java/br/com/mundomagia/app/PrivateSpellAudioMaterialTest.kt'
ARC='files/mmbr62-approved-test.zip'
def need(ok,msg):
    if not ok:raise RuntimeError(msg)
def sha(p):
    with open(p,'rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
def out(*a,timeout=60):
    return subprocess.check_output(list(map(str,a)),cwd=R,text=True,stderr=subprocess.STDOUT,timeout=timeout).strip()
def adb_shell(s):return out('adb','shell',s)
def app_shell(s):return adb_shell('run-as '+P+' sh -c '+shlex.quote(s))
def pkg_path(pkg):
    arr=adb_shell('/system/bin/pm path '+pkg).splitlines()
    need(len(arr)==1 and re.fullmatch(r'package:/data/app/[^\s]+/base\.apk',arr[0]),'Caminho de pacote inesperado: '+pkg)
    return arr[0][8:]
def remote_sha(path):return adb_shell('/system/bin/sha256sum '+shlex.quote(path)).split()[0]
def gate():
    need(out('adb','get-state')=='device','ADB desconectado')
    b=adb_shell('/system/bin/dumpsys battery')
    l=re.search(r'(?m)^\s*level:\s*(\d+)',b);t=re.search(r'(?m)^\s*temperature:\s*(\d+)',b)
    powered=bool(re.search(r'(?im)^\s*(?:AC|USB|Wireless) powered: true',b))
    need(l and t and (int(l[1])>=30 or powered and int(l[1])>=10) and int(t[1])<420,'Carga ou temperatura fora do limite')
def digest_rows(s):
    return {v[1].rsplit('/',1)[-1]:v[0] for v in (x.split(None,1) for x in s.splitlines()) if len(v)==2 and re.fullmatch(r'[0-9a-f]{64}',v[0])}
def save(f,d):f.write_text(json.dumps(d,indent=2,ensure_ascii=False)+'\n')
def exact_pass(log):
    current={};hits=[]
    for line in log.splitlines():
        m=re.fullmatch(r'INSTRUMENTATION_STATUS: (class|test)=(.+)',line.strip())
        if m:current[m[1]]=m[2]
        m=re.fullmatch(r'INSTRUMENTATION_STATUS_CODE: (-?\d+)',line.strip())
        if m:
            if int(m[1])<=0 and set(current)=={'class','test'}:
                if current['class']+'#'+current['test']==CASE:hits.append(int(m[1]))
            current={}
    return hits==[0] and bool(re.search(r'(?m)^OK \(1 test\)\s*$',log)) and not re.search(r'FAILURES!!!|INSTRUMENTATION_FAILED|shortMsg=',log)
def material_pass(s):
    if 'V3U_MATERIAL_EVENTS_BEGIN' not in s:
        return False
    events=s.split('V3U_MATERIAL_EVENTS_BEGIN',1)[1]
    ids=re.findall(r'spell_id=([a-z_]+) request_ms=\d+ media_progress_ms=\d+ completed=true',events)
    return len(ids)==62 and len(set(ids))==62 and 'start_request_proxy count=62' in events and 'media_progress_proxy count=62' in events

def classify(s):
    return ('PASS' if exact_pass(s) and material_pass(s) and all(x in s for x in ('V3U_OFFLINE_CONFIRMED','V3U_TARGET_AFTER_MATCH','V3U_TEST_AFTER_MATCH','V3U_LIBRARY_AFTER_MATCH','V3U_AUDIO62_EXIT 0','V3U_OFFLINE_FINISHED')) else ('NOT_PASS' if 'INSTRUMENTATION_STATUS_CODE: -2' in s or 'FAILURES!!!' in s else 'NO_RESULT'))
def collect(f):
    d=json.loads(f.read_text());need(d['case']==CASE and d['target_sha256']==APK,'Relatorio divergente')
    p=Path(d['log']);end=time.monotonic()+1500;seen=0
    while time.monotonic()<end:
        if p.exists():
            s=p.read_text(errors='replace')
            if len(s)>seen:print(s[seen:],end='',flush=True);seen=len(s)
            if 'V3U_OFFLINE_FINISHED' in s:
                state=classify(s);d.update(state=state,log_sha256=sha(p))
                save(f,d);print('V3U_AUDIO62_RESULT',state);print('REPORT',f)
                return 0 if state=='PASS' else 1
        time.sleep(2)
    print('COLLECTION_TIMEOUT: nao repita o teste. Restaure a rede e use --collect',f);return 1
def main():
    a=argparse.ArgumentParser();a.add_argument('--collect',type=Path);opts=a.parse_args()
    if opts.collect:return collect(opts.collect)
    E.mkdir(parents=True,exist_ok=True);ss=str(time.time_ns());f=E/('audio62-v3u-residual-'+ss+'.json');log=E/('audio62-v3u-residual-'+ss+'.log')
    d={'state':'PREFLIGHT','case':CASE,'target_sha256':APK,'log':str(log)}
    orig=None;patched=None;staged=False;detached=False;remote='/data/local/tmp/mmbr-v3u-audio62-'+ss+'.sh'
    try:
        for prior in E.glob('audio62-v3u-residual-*.json'):
            j=json.loads(prior.read_text())
            if j.get('state') == 'NOT_PASS' and j.get('test_apk_sha256') == '3da7159bfdbe1877bd4ee1af237e04c8704dc465d3742bce27706c46eb11ef40':
                continue
            if prior.name == 'audio62-v3u-residual-1798013061836369882.json' and j.get('state') == 'NOT_PASS':
                continue

            need(j.get('state') not in ('PREPARED','WAITING_OFFLINE','PASS','NOT_PASS','NO_RESULT'),'Ja existe tentativa material; consultar '+str(prior))
        d['head']=out('git','rev-parse','HEAD')
        gate()
        need(adb_shell('getprop ro.product.model')=='SM-S938B','Dispositivo divergente')
        target=pkg_path(P)
        need(remote_sha(target)==APK,'APK instalado divergente')
        need(sha(R/'app/build/outputs/apk/debug/app-debug.apk')==APK,'APK local divergente')
        need(sha(R/'app/src/main/java/br/com/mundomagia/app/LocalSpeechLab.kt')==SPEECH_SHA,'Fonte divergente')
        d['fixture_tested_sha256']=sha(SRC)
        archive=D/'MMBR_BIBLIOTECA_CANONICA_62_V1_CANDIDATA.zip'
        need(archive.is_file() and sha(archive)==LIB,'ZIP original 62 ausente ou divergente')
        with zipfile.ZipFile(archive) as z:
            need(z.testzip() is None,'CRC do ZIP 62 invalido')
            exp={Path(n).name:hashlib.sha256(z.read(n)).hexdigest() for n in z.namelist() if re.fullmatch(r'spell_audio/[a-z_]+\.ogg',n)}
        need(len(exp)==62,'Quantidade de clipes divergente')
        clipcmd='/system/bin/sha256sum '+' '.join('files/spell_audio_62_v1/'+n for n in sorted(exp))
        need(app_shell('test ! -e files/spell_audio_62_v1.previous && echo READY')=='READY','Backup da biblioteca existente; nao alterar')
        need(digest_rows(app_shell(clipcmd))==exp,'Biblioteca atual nao coincide 62/62; nao alterar')
        print('LIBRARY_62_MATCH; TARGET_V3U_MATCH',flush=True)
        testapk=R/'app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk'
        expected_test='824a3f057132816de7a6dae058a547e7f4947245e96404fb821f91b55781bef7'
        need(sha(testapk)==expected_test,'APK instrumental local divergente')
        d['test_apk_sha256']=expected_test
        testpath=pkg_path(T)
        need(remote_sha(testpath)==expected_test,'APK instrumental instalado divergente')
        need(RUNNER+' (target='+P+')' in adb_shell('/system/bin/pm list instrumentation'),'Runner divergente')
        # Do not requery pm after wireless ADB drops. Pin already authenticated paths.
        if app_shell('test -e '+ARC+' && echo PRESENT || echo ABSENT')=='PRESENT':
            need(digest_rows(app_shell('/system/bin/sha256sum '+ARC)).get(Path(ARC).name)==LIB,'Arquivo de teste preexistente divergente')
        else:
            with archive.open('rb') as inp:
                subprocess.run(['adb','exec-in','run-as '+P+' sh -c '+shlex.quote('umask 077; set -C; cat > '+ARC)],cwd=R,stdin=inp,check=True,timeout=60)
            staged=True
            need(digest_rows(app_shell('/system/bin/sha256sum '+ARC)).get(Path(ARC).name)==LIB,'Copia temporaria divergente')
        # Confirm shell's ability to read paths before changing connectivity.
        q=shlex.quote
        expected='\n'.join(exp[n]+'  files/spell_audio_62_v1/'+n for n in sorted(exp))
        cleanup='run-as '+P+' sh -c '+q('if [ "$(sha256sum '+ARC+' | cut -d " " -f1)" = '+LIB+' ]; then rm -f '+ARC+'; fi') if staged else ':'
        shell=f"""#!/system/bin/sh
finish() {{
  {cleanup}
  rm -f {q(remote)}
  echo V3U_OFFLINE_FINISHED
}}
trap finish EXIT
target={q(target)}
testapk={q(testpath)}
check_hash() {{ [ "$( /system/bin/sha256sum "$1" | cut -d ' ' -f1 )" = "$2" ]; }}
[ "$(/system/bin/id -u)" = 2000 ] || {{ echo SHELL_UID_INVALID; exit 1; }}
check_hash "$target" {APK} && check_hash "$testapk" {d['test_apk_sha256']} || {{ echo INITIAL_PINNED_APK_MISMATCH; exit 1; }}
echo V3U_OFFLINE_WAITING
n=0
while [ "$n" -lt 180 ]; do
  if /system/bin/dumpsys connectivity | grep -Eiq '^[[:space:]]*Active default network:[[:space:]]*(none|null|-1)[[:space:]]*$'; then
    echo V3U_OFFLINE_CONFIRMED
    break
  fi
  sleep 1
  n=$((n+1))
done
[ "$n" -lt 180 ] || {{ echo V3U_OFFLINE_TIMEOUT; exit 1; }}
check_hash "$target" {APK} && check_hash "$testapk" {d['test_apk_sha256']} || {{ echo OFFLINE_PINNED_APK_UNREADABLE_OR_MISMATCH; exit 1; }}
/system/bin/logcat -T 1 -v threadtime -s MMBR62_PRIVATE:I TestRunner:I MMBR_AV:I > {q(str(log)+".events")} 2>&1 &
capture_pid=$!
sleep 1
kill -0 "$capture_pid" || exit 1
timeout 1200 /system/bin/am instrument -w -r -e class {q(CASE)} -e mmbrPrivateSpellAudio true {q(RUNNER)}
rc=$?
sleep 1
kill "$capture_pid" 2>/dev/null || true
wait "$capture_pid" 2>/dev/null || true
echo V3U_MATERIAL_EVENTS_BEGIN
cat {q(str(log)+".events")}
echo V3U_MATERIAL_EVENTS_END
echo V3U_AUDIO62_EXIT "$rc"
if check_hash "$target" {APK}; then echo V3U_TARGET_AFTER_MATCH; fi
if check_hash "$testapk" {d['test_apk_sha256']}; then echo V3U_TEST_AFTER_MATCH; fi
ACTUAL=$(run-as {P} sh -c {q(clipcmd)})
EXPECTED={q(expected)}
if [ "$ACTUAL" = "$EXPECTED" ]; then echo V3U_LIBRARY_AFTER_MATCH; fi
exit "$rc"
"""
        need(adb_shell('command -v nohup && command -v timeout && test -w '+q(str(E))+' && echo READY').endswith('READY'),'Shell indisponivel')
        subprocess.run(['adb','shell','umask 077; set -C; cat > '+q(remote)],cwd=R,input=shell.encode(),check=True,timeout=30)
        d.update(state='PREPARED',shell_sha256=hashlib.sha256(shell.encode()).hexdigest(),archive_staged_by_script=staged);save(f,d)
        pid=adb_shell('nohup /system/bin/sh '+q(remote)+' > '+q(str(log))+' 2>&1 </dev/null & echo $!')
        detached=True;need(pid.isdigit(),'PID nao confirmado; consultar log sem repetir')
        for i in range(30):
            if log.exists() and 'V3U_OFFLINE_WAITING' in log.read_text(errors='replace'):break
            if log.exists() and 'V3U_OFFLINE_FINISHED' in log.read_text(errors='replace'):raise RuntimeError('Job interrompido antes do offline; consulte log')
            time.sleep(.5)
        else:raise RuntimeError('Job nao confirmou espera; nao desligue rede')
        d.update(state='WAITING_OFFLINE',pid=pid);save(f,d)
        print('V3U_AUDIO62_READY: ative modo aviao e desligue Wi-Fi dentro de 180s; aguarde. Depois restaure a rede.',flush=True)
        print('REPORT',f,flush=True);return collect(f)
    except Exception as ex:
        if not detached:
            if staged:
                try:app_shell('if [ "$(sha256sum '+ARC+' | cut -d " " -f1)" = '+LIB+' ]; then rm -f '+ARC+'; fi')
                except Exception:pass
            d.update(state='BLOCKED',reason=str(ex));save(f,d)
        print('V3U_AUDIO62_BLOCKED',ex,'REPORT',f,flush=True);return 1
if __name__=='__main__':sys.exit(main())
