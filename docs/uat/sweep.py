import sys, json, time, subprocess; sys.path.insert(0,'.')
import os; os.environ['BASE']='http://localhost:8083'
from h import *
def q(sql): return subprocess.run(['./db.sh',sql],capture_output=True,text=True,env={**os.environ,'DB':'wave_uat2'}).stdout.strip().split('\n')[0]
SA=[l.split('=',1)[1].strip() for l in open('/home/dennis-ngugi/Downloads/wave/src/main/resources/application.properties') if l.startswith('app.superadmin.password=')][0]
sa=U('sa'); r=sa.login('superadmin@digitaldividedata.com',SA); print('login',loc(r))
ids={'client':q('select min(id) from client'),'project':q('select id from project where id in (select project_id from task_project group by project_id having count(*)>1) limit 1'),
 'task':q('select task_id from task_project tp join task t on t.id=tp.task_id where t.task_name<>"Project Down Time" limit 1'),
 'subtask':q('select s.id from subtask s join task_subtask ts on ts.subtask_id=s.id join task t on t.id=ts.task_id where t.task_name<>"Project Down Time" limit 1'),
 'emp':q("select id from `user` where user_type='Employee' limit 1"),'sup':q("select id from `user` where user_type='Supervisor' and username not like 'Ddd%' limit 1"),
 'pm':q("select id from `user` where user_type='ProjectManager' limit 1"),'sm':q("select id from `user` where user_type='SolutionsManager' limit 1"),
 'admin':q("select id from `user` where user_type='Admin' limit 1"),'log':q('select min(id) from productivity'),'any':q('select min(id) from `user`')}
print(ids)
def fill(p):
    def f(m):
        n=m.group(1).lower()
        for k,v in [('client',ids['client']),('project',ids['project']),('task',ids['task']),('subtask',ids['subtask']),('log',ids['log']),('supervisor',ids['sup']),('employee',ids['emp']),('projectmanager',ids['pm']),('solutions',ids['sm']),('adminid',ids['admin']),('emp',ids['emp'])]:
            if k in n: return str(v)
        return ids['any']
    return re.sub(r'\{([^}]+)\}',f,p)
routes=[r for r in json.load(open('routes.json')) if r[0]=='Get']
SKIP=re.compile(r'delete|archive|toggle|reset-|remove|restore|logout|/live$|/read|download|template$|status/|report-status|/bell')
res=[]
for _,p,f in routes:
    if SKIP.search(p): continue
    path=fill(p); t=time.time()
    try: r=sa.get(path); code=r.status_code; l=loc(r).replace(BASE,''); n=len(r.content)
    except Exception as ex: code='EXC'; l=str(ex)[:60]; n=0
    dt=time.time()-t; res.append((path,code,l,round(dt,2),n))
bad=[x for x in res if x[1]=='EXC' or (isinstance(x[1],int) and x[1]>=400)]
slow=[x for x in res if x[3]>2]
print('pages tested',len(res),'| errors',len(bad),'| slow(>2s)',len(slow))
for x in bad: print(' ERR',x)
for x in slow: print(' SLOW',x)
print('median time',sorted(x[3] for x in res)[len(res)//2],'max',max(x[3] for x in res))
json.dump(res,open('sweep.json','w'))
