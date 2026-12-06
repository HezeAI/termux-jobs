'use strict';
// Own one server child. Drain stderr; publish only fixed diagnostic codes, never raw output.
const {spawn}=require('node:child_process');
const fs=require('node:fs');
const {StringDecoder}=require('node:string_decoder');
function argumentsFor(endpoint,sandbox,approval,questions){
 if(typeof endpoint!=='string'||!endpoint.startsWith('/')||endpoint.includes('\0')||Buffer.byteLength(endpoint)>100||!['danger-full-access','workspace-write','read-only'].includes(sandbox)||!['untrusted','on-request','never'].includes(approval)||!['0','1'].includes(questions))throw Error('INVALID_LAUNCH');
 // 0.166 rejects untrusted in public CLI/TOML config. The chat controller sends
 // the requested policy through thread/start or thread/resume and verifies it.
 const bootstrap=approval==='untrusted'?'on-request':approval;
 return ['--no-daemon',...(questions==='1'?['--enable','default_mode_request_user_input']:[]),'-c','sandbox_mode='+JSON.stringify(sandbox),'-c','approval_policy='+JSON.stringify(bootstrap),'app-server','--listen','unix://'+endpoint];
}
function reason(value){
 if(/approval_policy\s*=\s*"untrusted" is no longer supported/.test(value))return 'UNSUPPORTED_APPROVAL_CONFIG';
 if(/Address already in use|address.*in use|EADDRINUSE/i.test(value))return 'SOCKET_IN_USE';
 if(/Permission denied|EACCES/i.test(value))return 'ACCESS_DENIED';
 if(/unexpected argument|unrecognized (?:option|argument)/i.test(value))return 'UNSUPPORTED_ARGUMENT';
 if(/No such file or directory|ENOENT/i.test(value))return 'FILE_NOT_FOUND';
 return '';
}
// Recheck the spawned child's identity at every signal, and refuse uncertain targets.
function identityFor(pid,read=fs.readFileSync){
 try{const stat=read('/proc/'+pid+'/stat','utf8'),end=stat.lastIndexOf(')');if(end<0)return null;const fields=stat.slice(end+2).split(' ');return fields[0]!=='Z'&&/^\d+$/.test(fields[19]||'')&&/^\d+$/.test(fields[1]||'')?{start:fields[19],parent:Number(fields[1])}:null;}catch{return null;}
}
function signalOwned(child,identity,signal,read=fs.readFileSync){
 const current=identityFor(child.pid,read);
 if(!identity||identity.parent!==process.pid||!current||current.parent!==identity.parent||current.start!==identity.start||child.exitCode!==null||child.signalCode!==null)return false;
 try{return child.kill(signal);}catch{return false;}
}
function launch(argv){
 const [endpoint,sandbox,approval,questions,language]=argv;let args;
 try{args=argumentsFor(endpoint,sandbox,approval,questions);}catch{process.stderr.write('Codex: INVALID_LAUNCH\n');process.exitCode=2;return;}
 // The app may acquire this same permanent per-run gate to cancel a launch
 // that has not started. A crash after acquiring it is deliberately unknown.
 try{fs.writeFileSync(endpoint+'.v4-start','L',{mode:0o600,flag:'wx'});}catch{process.stderr.write('Codex: START_GATE_UNAVAILABLE\n');process.exitCode=1;return;}
 let seenSocket=false;let spawnFailed=false;let child,identity=null,spawned=false,stopping=false,timer,watcher,diagnostic='',tail='';const decoder=new StringDecoder('utf8');
 const descriptions={UNSUPPORTED_APPROVAL_CONFIG:['CLI отверг настройку approval_policy=untrusted.','The CLI rejected approval_policy=untrusted.'],SOCKET_IN_USE:['Сокет уже занят.','The socket is already in use.'],ACCESS_DENIED:['При запуске получен отказ в доступе.','Startup reported access denied.'],UNSUPPORTED_ARGUMENT:['CLI не поддерживает переданный параметр.','The CLI does not support a supplied argument.'],FILE_NOT_FOUND:['При запуске не найден необходимый файл.','Startup reported a missing file.'],CLI_NOT_FOUND:['Codex не найден в PATH этой среды.','Codex was not found in this environment PATH.'],SPAWN_FAILED:['Не удалось создать процесс Codex.','Could not create the Codex process.']};
 const emit=(code,status)=>process.stderr.write((language==='ru'?'Codex: процесс app-server завершился':'Codex: app-server process exited')+' ['+code+']'+(Number.isInteger(status)?' (exit '+status+')':'')+(descriptions[code]?' '+descriptions[code][language==='ru'?0:1]:'')+'\n');
 child=spawn('codex',args,{stdio:['ignore','ignore','pipe']});
 child.once('spawn',()=>{spawned=true;identity=identityFor(child.pid);try{const ns=fs.readlinkSync('/proc/self/ns/pid');if(identity&&identity.parent===process.pid&&/^pid:\[\d+\]$/.test(ns))fs.writeFileSync(endpoint+'.v4-child.json',JSON.stringify({schema:1,pid:child.pid,start:identity.start,pidNamespace:ns}),{mode:0o600,flag:'wx'});}catch{}if(stopping)sendStop();});
 child.stderr.on('data',chunk=>{if(!seenSocket)try{seenSocket=fs.statSync(endpoint).isSocket();}catch{}if(seenSocket){tail='';diagnostic='';return;}const text=tail+decoder.write(chunk);diagnostic=reason(text)||diagnostic;tail=text.slice(-256);});
 child.once('error',error=>{spawnFailed=true;tail='';emit(error.code==='ENOENT'?'CLI_NOT_FOUND':'SPAWN_FAILED');process.exitCode=127;});
 let attempts=0,termSent=false,escalate=false,killAttempts=0;
 const sendStop=()=>{if(!spawned)return;if(termSent){if(!escalate||killAttempts>=10)return;killAttempts++;if(signalOwned(child,identity,'SIGKILL'))killAttempts=10;else if(killAttempts===10)process.stderr.write('Codex: STOP_UNVERIFIED\n');return;}if(attempts>=10)return;attempts++;if(signalOwned(child,identity,'SIGTERM')){termSent=true;timer=setTimeout(()=>{escalate=true;sendStop();},8000);timer.unref();}else if(attempts===10)process.stderr.write('Codex: STOP_UNVERIFIED\n');};
 const stop=()=>{stopping=true;sendStop();};
 const checkStop=()=>{if(stopping){sendStop();return;}try{if(fs.statSync(endpoint+'.stop').isFile())stop();}catch{}};
 let directoryWatcher;try{directoryWatcher=fs.watch(require('node:path').dirname(endpoint),{persistent:false},checkStop);directoryWatcher.on('error',()=>{directoryWatcher.close();});}catch{}
 watcher=setInterval(checkStop,1000);watcher.unref();checkStop();
 for(const signal of ['SIGINT','SIGTERM','SIGHUP'])process.on(signal,stop);
 child.once('close',(code,signal)=>{clearTimeout(timer);clearInterval(watcher);directoryWatcher?.close();try{fs.writeFileSync(endpoint+'.v4-exited','x',{mode:0o600,flag:'wx'});}catch{}if(spawnFailed){process.exitCode=127;return;}tail='';for(const name of ['SIGINT','SIGTERM','SIGHUP'])process.removeListener(name,stop);if(stopping)try{fs.writeFileSync(endpoint+'.stopped','x',{mode:0o600});}catch{}if((Number.isInteger(code)&&code!==0)||(!stopping&&signal))emit(diagnostic||'PROCESS_EXIT',code);process.exitCode=Number.isInteger(code)&&code!==0?code:stopping?130:Number.isInteger(code)?code:signal?1:0;});
}
module.exports={argumentsFor,reason,identityFor,signalOwned};
if(require.main===module)launch(process.argv.slice(2));
