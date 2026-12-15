import sys, os, subprocess, datetime, io, time
os.environ['BASE']='http://localhost:8084'; os.environ['DB']='wave_uat3'
sys.path.insert(0,'.'); sys.path.insert(0,'../pylib')
import warnings; warnings.filterwarnings('ignore')
from h import *
import openpyxl
def q(sql): return subprocess.run(['./db.sh',sql],capture_output=True,text=True,env=os.environ).stdout.strip()
SA=[l.split('=',1)[1].strip() for l in open('/home/dennis-ngugi/Downloads/wave/src/main/resources/application.properties') if l.startswith('app.superadmin.password=')][0]
PW='Uat#Pass2026'; today=datetime.date.today(); T=str(today)
sa=U('sa'); sa.login('superadmin@digitaldividedata.com',SA)
def mk(path,d): return sa.post(path,d,page=path)
mk('/superadmin/add-admin',{'fullName':'UAT Admin','username':'uat.admin','email':'a@example.com'})
for u,n in [('uat.pm','PM'),('uat.sup','Sup'),('uat.sup2','Sup2'),('uat.sm','SM')]:
    mk({'uat.pm':'/admin/add-project-manager','uat.sup':'/admin/add-supervisor','uat.sup2':'/admin/add-supervisor','uat.sm':'/admin/add-solutions-manager'}[u],{'fullName':'UAT '+n,'username':u,'email':u+'@example.com'})
mk('/admin/add-client',{'clientName':'C One','clientCode':'C1'}); mk('/admin/add-client',{'clientName':'C Two','clientCode':'C2'})
def user_id(n): return q("select id from `user` where username='%s'"%n)
def login_new(name,pw0=None):
    u=U(name); u.login(name,pw0 or name); u.post('/changePassword',{'currentPassword':pw0 or name,'newPassword':PW,'confirmPassword':PW},page='/first-login'); u=U(name); u.login(name,PW); return u
adm=login_new('uat.admin'); pm=login_new('uat.pm'); sup=login_new('uat.sup'); sup2=login_new('uat.sup2'); sm=login_new('uat.sm')
# R1: two projects in a row with default config (previously the 2nd failed)
r1=adm.post('/admin/add-project',{'clientId':1,'projectName':'Proj One','projectCode':'P1','description':'x','office':'NBO','serviceLine':'DIGITIZATION','subTaskStatus':'OPEN'},page='/admin/add-project')
r2=adm.post('/admin/add-project',{'clientId':2,'projectName':'Proj Two','projectCode':'P2','description':'x','office':'NBO','serviceLine':'AUTONOMY','subTaskStatus':'OPEN'},page='/admin/add-project')
rec('R1','FIX blocker: create two projects in a row (default PM lookup)', r1.status_code==302 and r2.status_code==302 and q('select count(*) from project')=='2' and q("select count(*) from `user` where user_type='ProjectManager' and username like 'DddDefault%'")=='1', (r1.status_code,r2.status_code,q('select count(*) from project')))
pid1,pid2=q("select id from project where project_code='P1'"),q("select id from project where project_code='P2'")
adm.post('/admin/add-task',{'taskName':'Task A','projectId':pid1,'managerIds':user_id('uat.pm'),'office':'NBO'},page='/admin/add-task')
adm.post('/admin/add-task',{'taskName':'Task B','projectId':pid2,'managerIds':user_id('uat.pm'),'office':'NBO'},page='/admin/add-task')
ta,tb=q("select id from task where task_name='Task A'"),q("select id from task where task_name='Task B'")
def addsub(name,task,supid): return adm.post('/admin/add-subtask',{'subtaskName':name,'taskId':task,'supervisorIds':supid,'unitType':'RECORDS','subTaskStatus':'OPEN','targetProductivity':50,'upperBoundProductivity':100,'targetsManaged':'false','targetLevel':'Not Managed','office':'NBO'},page='/admin/add-subtask')
addsub('Sub A',ta,user_id('uat.sup')); addsub('Sub B',tb,user_id('uat.sup2'))
sa_,sb_=q("select id from subtask where subtask_name='Sub A'"),q("select id from subtask where subtask_name='Sub B'")
sup.post('/supervisor/add-employee',{'fullName':'Emp A','employeeId':'7001','email':'ea@example.com','subtaskIds':sa_},page='/supervisor/add-employee')
sup2.post('/supervisor/add-employee',{'fullName':'Emp B','employeeId':'7002','email':'eb@example.com','subtaskIds':sb_},page='/supervisor/add-employee')
ea=login_new('7001'); eb=login_new('7002'); eaid,ebid=user_id('7001'),user_id('7002')
def log(u,proj,task,sub,date=T,st='08:00',en='10:00',units=60,late=''):
    return u.post('/employee/fill-productivity',{'date':date,'startTime':st,'endTime':en,'breakTime':'00:00','breaks':'','entryMode':'MANUAL','unitsCompleted':units,'reasonLow':'','lateReason':late,'selectedProjectId':proj,'selectedTaskId':task,'selectedSubtaskId':sub,'typingPractice':''},page='/employee/fill-productivity')
log(ea,pid1,ta,sa_); log(eb,pid2,tb,sb_)
lida=q('select id from productivity where employee_id=%s limit 1'%eaid); lidb=q('select id from productivity where employee_id=%s limit 1'%ebid)
print('setup ok: subA',sa_,'subB',sb_,'empA',eaid,'empB',ebid,'logA',lida,'logB',lidb)
def denied(r,marker=None):
    l=loc(r).replace(BASE,'')
    return r.status_code in (403,404) or (r.status_code in (301,302,303) and (l in ('/','/dashboard') or 'panel' in l or 'my-subtasks' in l)) or (marker and r.status_code==200 and marker not in r.text)
# ---- R2..: supervisor scoping (attacker = sup (project A) against project B)
rec('S1','FIX sup1 cannot view logs of other-project employee', denied(sup.get('/supervisor/view-productivity-logs/%s'%ebid),'Emp B'))
rec('S2','FIX sup1 cannot open edit form of other-project log', denied(sup.get('/supervisor/edit-productivity-log/%s'%lidb),'value="60"'))
rec('S3','FIX sup1 cannot view other-project subtask team', denied(sup.get('/supervisor/view-employees/%s'%sb_),'Emp B'))
rec('S4','FIX sup1 cannot open other-project subtask dashboard', denied(sup.get('/supervisor/view-subtask-dashboard-classic/%s'%sb_),'Emp B'))
rec('S5','FIX sup1 cannot open other-project report page', denied(sup.get('/supervisor/pull-subtaskreport/%s'%sb_),'Sub B'))
rec('S7','FIX sup1 cannot open edit-employee for other-project employee', denied(sup.get('/supervisor/edit-employee/%s'%ebid),'Emp B'))
sup.get('/supervisor/delete-productivity-log/%s'%lidb); rec('S11','FIX sup1 cannot DELETE other-project log', q('select count(*) from productivity where id=%s'%lidb)=='1')
sup.get('/supervisor/toggle-employee/%s'%ebid); rec('S12','FIX sup1 cannot deactivate other-project employee', q('select is_active+0 from `user` where id=%s'%ebid)=='1')
sup.post('/supervisor/edit-productivity-log/%s'%lidb,{'unitsCompleted':1,'date':T,'startTime':'08:00','endTime':'10:00','reasonLow':'x'},page='/supervisor/panel'); rec('S13','FIX sup1 cannot EDIT other-project log', q('select units_completed from productivity where id=%s'%lidb)=='60')
n0=q('select count(*) from `user`'); sup.post('/supervisor/add-employee',{'fullName':'Sneaky','employeeId':'7777','email':'sn@example.com','subtaskIds':sb_},page='/supervisor/add-employee'); rec('K10','FIX sup1 cannot add employee to other-project subtask', q("select count(*) from subtask_employee se join `user` u on u.id=se.employee_id where u.username='7777' and se.subtask_id=%s"%sb_)=='0')
sup.post('/supervisor/add-employee',{'id':ebid,'fullName':'Hacked','employeeId':'7002','email':'eb@example.com','subtaskIds':sb_},page='/supervisor/add-employee'); rec('K10b','FIX sup1 cannot EDIT other-project employee record', q("select full_name from `user` where id=%s"%ebid)=='Emp B', q("select full_name from `user` where id=%s"%ebid))
# report-job IDOR
r=sup.post('/supervisor/request-subtaskreport/%s'%sa_,{'startDate':str(today-datetime.timedelta(days=7)),'endDate':T},page='/supervisor/pull-subtaskreport/%s'%sa_); jid=r.json().get('jobId') if r.status_code==200 else None
time.sleep(4)
d=sup.get('/supervisor/download-report/%s'%jid); rec('RP1','sup1 generates + downloads own report (still works)', d.status_code==200 and d.content[:2]==b'PK', (r.status_code,d.status_code))
d2=sup2.get('/supervisor/download-report/%s'%jid); rec('RP2','FIX sup2 cannot download sup1 report by job id', not (d2.status_code==200 and d2.content[:2]==b'PK'), d2.status_code)
st=sup2.get('/supervisor/report-status/%s'%jid); rec('RP3','FIX other supervisor cannot read job status', st.status_code in (403,404), st.status_code)
st=sup.get('/supervisor/report-status/%s'%jid); rec('RP4','status of own job works and hides filePath', st.status_code==200 and 'filePath' not in st.text and '"status"' in st.text, st.text[:120])
r=sup2.post('/supervisor/request-subtaskreport/%s'%sa_,{'startDate':T,'endDate':T},page='/supervisor/panel'); rec('RP5','FIX sup2 cannot request report on sup1 subtask', r.status_code in (403,404), r.status_code)
# ---- legit access still works
rec('L1','sup1 sees own subtask team', sup.get('/supervisor/view-employees/%s'%sa_).status_code==200 and 'Emp A' in sup.get('/supervisor/view-employees/%s'%sa_).text)
rec('L2','sup1 sees own employee logs', 'Emp A' in sup.get('/supervisor/view-productivity-logs/%s'%eaid).text)
rec('L3','sup1 opens edit form of own employee log', 'value="60"' in sup.get('/supervisor/edit-productivity-log/%s'%lida).text)
sup.post('/supervisor/edit-productivity-log/%s'%lida,{'unitsCompleted':75,'date':T,'startTime':'08:00','endTime':'10:00','reasonLow':''},page='/supervisor/panel'); rec('L4','sup1 edits own employee log (60->75)', q('select units_completed from productivity where id=%s'%lida)=='75', q('select units_completed from productivity where id=%s'%lida))
rec('L5','sup1 opens own subtask dashboard', sup.get('/supervisor/view-subtask-dashboard-classic/%s'%sa_).status_code==200)
sup.get('/supervisor/toggle-employee/%s'%eaid); rec('L6','sup1 deactivates own employee', q('select is_active+0 from `user` where id=%s'%eaid)=='0'); sup.get('/supervisor/toggle-employee/%s'%eaid)
sup.post('/supervisor/add-employee',{'fullName':'Emp A2','employeeId':'7003','email':'ea2@example.com','subtaskIds':sa_},page='/supervisor/add-employee'); rec('L7','sup1 adds employee to own subtask', q("select count(*) from `user` where username='7003'")=='1')
rec('L8','admin opens any team/logs', adm.get('/supervisor/view-employees/%s'%sb_).status_code==200 and 'Emp B' in adm.get('/supervisor/view-productivity-logs/%s'%ebid).text)
rec('L9','PM opens project team (view-subtask-employees redirect)', (lambda r:(r.status_code==302 and 'view-employees' in loc(r)))(pm.get('/project-manager/view-subtask-employees/%s'%sa_)) and pm.get('/supervisor/view-employees/%s'%sa_).status_code==200)
r=pm.get('/project-manager/view-subtask-employees/%s'%sa_)
# R-fixes
rec('R3','FIX PM "view employees" no longer drops the connection', r.status_code==302, r.status_code)
r=sm.get('/employee/fill-productivity'); rec('R4','FIX SM opening employee form no longer errors', r.status_code==302 and 'profile' in loc(r), (r.status_code,loc(r)))
# archived
adm.get('/admin/archive-project/%s'%pid1); n0=q('select count(*) from productivity'); log(ea,pid1,ta,sa_,st='12:00',en='13:00'); rec('R7','FIX server refuses logging to an archived project', q('select count(*) from productivity')==n0); adm.get('/admin/unarchive-project/%s'%pid1)
n0=q('select count(*) from productivity'); log(ea,pid1,ta,sa_,st='12:00',en='13:00'); rec('R7b','logging works again after unarchive', int(q('select count(*) from productivity'))>int(n0))
# delete keeps shared downtime
dt0=q("select count(*) from task where task_name='Project Down Time'"); ds0=q("select count(*) from subtask where subtask_name in ('Meeting','Break Time')")
adm.get('/admin/delete-project/%s'%pid2)
rec('R8','FIX deleting a project keeps shared downtime task + default subtasks', q("select count(*) from project where id=%s"%pid2)=='0' and q("select count(*) from task where task_name='Project Down Time'")==dt0 and q("select count(*) from subtask where subtask_name in ('Meeting','Break Time')")==ds0, (dt0,ds0,q("select count(*) from task where task_name='Project Down Time'")))
rec('R8b','project 1 still linked to downtime task after project 2 deleted', q("select count(*) from task_project tp join task t on t.id=tp.task_id where tp.project_id=%s and t.task_name='Project Down Time'"%pid1)=='1')
# batch upload
H=['ClientID','ProjectID','ProjectName','Office','ServiceLine','ProjectStatus','TaskName','SubtaskName','SubtaskUnitType','SubtaskStatus','SubtaskProductivity','SubtaskUpperBoundProductivity']
w=openpyxl.Workbook(); ws=w.active; ws.title='Projects'; ws.append(H); ws.append(['C1','B-100','Batch Project','NBO','DATA_SERVICES','OPEN','Annotation','Boxes','TASK','OPEN',40,60]); ws.append(['C1','B-100','Batch Project','NBO','DATA_SERVICES','OPEN','Annotation','QC','TASK','OPEN',80,120]); b=io.BytesIO(); w.save(b)
r=adm.post('/admin/batch-upload-projects',{},files={'batchFile':('good.xlsx',b.getvalue(),'application/octet-stream')},page='/admin/batch-upload-projects')
rec('BU1','FIX batch upload valid workbook creates project+2 subtasks', q("select count(*) from project where project_code='B-100'")=='1' and q("select count(*) from subtask where subtask_name in ('Boxes','QC')")=='2', (r.status_code,loc(r)))
