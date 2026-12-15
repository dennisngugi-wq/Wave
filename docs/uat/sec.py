import sys, subprocess, time; sys.path.insert(0,'.')
exec(open('p1.py').read().split("sa=U('sa')")[0])
NEWPW='Uat#Pass2026'
def q(sql): return subprocess.run(['./db.sh',sql],capture_output=True,text=True).stdout.strip()
adm=U('adm'); adm.login('uat.admin',NEWPW)
# CSRF
n0=q('select count(*) from client')
r=requests.Session().post(BASE+'/login',data={'username':'x','password':'y'},allow_redirects=False); rec('SEC1','login POST without CSRF token is refused', r.status_code==403, r.status_code)
r=adm.s.post(BASE+'/admin/add-client',data={'clientName':'CSRF Client','clientCode':'CSRF'},allow_redirects=False); rec('SEC2','authenticated POST without CSRF token is refused', r.status_code==403 and q('select count(*) from client')==n0, (r.status_code,))
# GET state-change = CSRF
q("insert into client (client_name,client_code,archived) values ('GetDel','GD',0)") 
cid=q("select id from client where client_code='GD'")
r=adm.get('/admin/delete-client/%s'%cid); rec('SEC3','destructive action must not run on a plain GET (delete-client)', q("select count(*) from client where client_code='GD'")!='0', 'client deleted by simple link/img request (no CSRF token): %s'%r.status_code)
r=adm.get('/admin/archive-client/1'); rec('SEC3b','archive-client runs on GET', False, r.status_code) if q('select archived+0 from client where id=1')=='1' else rec('SEC3b','archive-client blocked on GET',True)
adm.get('/admin/unarchive-client/1')
# cookies / headers
s=requests.Session(); r=s.get(BASE+'/',allow_redirects=False)
print('login page headers:',{k:v for k,v in r.headers.items() if k.lower() in ('set-cookie','x-frame-options','content-security-policy','x-content-type-options','strict-transport-security','referrer-policy','server','cache-control')})
r=adm.s.get(BASE+'/dashboard',allow_redirects=False); ck=[c for c in adm.s.cookies]; print('cookies:',[(c.name,c.secure,c._rest) for c in ck])
for h in ['x-frame-options','content-security-policy','x-content-type-options','referrer-policy']:
    rec('SEC4','response header present: '+h, h in {k.lower() for k in r.headers}, 'missing')
# brute force
bad=0
for i in range(25):
    rr=U('b').login('9001','wrong%d'%i)
rr=U('b'); lr=rr.login('9001',NEWPW); rec('SEC5','no lockout/throttle after 25 failed logins (account still usable at once)', False if loc(lr).endswith('/dashboard') else True, 'Correct password accepted immediately after 25 failures => unlimited guessing; there is no lockout or rate limit')
# actuator / info leaks
for p in ['/actuator','/actuator/health','/actuator/env','/h2-console','/swagger-ui.html','/v3/api-docs','/error','/robots.txt','/.git/config','/application.properties','/static/../application.properties','/logs/wave.log']:
    r=requests.get(BASE+p,allow_redirects=False); print('  probe',p,r.status_code,loc(r))
# open redirect
r=requests.get(BASE+'/?continue=http://evil.example',allow_redirects=False); print('open redirect ?continue',r.status_code,loc(r))
r=requests.get(BASE+'/login?continue=//evil.example',allow_redirects=False); print('login GET',r.status_code,loc(r))
# unauthenticated dashboard is public?
r=requests.get(BASE+'/dashboard',allow_redirects=False); print('anon /dashboard',r.status_code,loc(r))
r=requests.get(BASE+'/dashboard/anything',allow_redirects=False); print('anon /dashboard/anything',r.status_code,loc(r))
