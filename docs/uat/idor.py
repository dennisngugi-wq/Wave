import sys, subprocess; sys.path.insert(0,'.')
exec(open('p1.py').read().split("sa=U('sa')")[0])
NEWPW='Uat#Pass2026'
def q(sql): return subprocess.check_output(['./db.sh',sql]).decode().strip()
sup=U('sup'); sup.login('uat.sup',NEWPW); pm=U('pm'); pm.login('uat.pm',NEWPW); emp=U('emp'); emp.login('9001',NEWPW)
def blocked(r, marker=None):
    l=loc(r).replace(BASE,'')
    if r.status_code in (403,404): return True
    if r.status_code in (301,302,303) and (l in ('/','/dashboard') or l.startswith('/supervisor/panel') or l.startswith('/project-manager/panel') or 'approvals' in l or l.startswith('/supervisor/my-subtasks')): return True
    if marker and r.status_code==200 and marker not in r.text: return True
    return False
def chk(id_, desc, r, marker=None):
    b=blocked(r,marker); rec(id_, desc+' [must be blocked]', b, (r.status_code, loc(r), 'marker present' if marker and marker in r.text else ''))
V='UAT Employee Two'
# READ
chk('S1','sup1 views logs of other-project employee 13', sup.get('/supervisor/view-productivity-logs/13'), V)
chk('S2','sup1 opens edit form for other-project log 8', sup.get('/supervisor/edit-productivity-log/8'), 'value="60"')
chk('S3','sup1 views other-project subtask 9 team', sup.get('/supervisor/view-employees/9'), V)
chk('S4','sup1 team dashboard of other-project subtask 9', sup.get('/supervisor/view-subtask-dashboard-classic/9'), V)
chk('S5','sup1 pulls report for other-project subtask 9', sup.get('/supervisor/pull-subtaskreport/9'), 'P2 Subtask')
chk('S6','sup1 person report for other employee', sup.get('/people/13'), V)
chk('S7','sup1 edit-employee form for other-project employee 13', sup.get('/supervisor/edit-employee/13'), V)
chk('S8','pm1 views other-project tasks (project 5)', pm.get('/project-manager/view-subtasks/5'), 'P2 Subtask')
chk('S9','pm1 person report for other-project employee', pm.get('/people/13'), V)
chk('S10','pm1 views logs of other-project employee 13', pm.get('/supervisor/view-productivity-logs/13'), V)
# WRITE (check DB afterwards)
n0=q('select count(*) from productivity where id=8')
r=sup.get('/supervisor/delete-productivity-log/8'); rec('S11','sup1 DELETES other-project log 8 via GET', q('select count(*) from productivity where id=8')==n0, (r.status_code,loc(r)))
u0=q('select is_active+0 from `user` where id=13')
r=sup.get('/supervisor/toggle-employee/13'); rec('S12','sup1 deactivates other-project employee 13 via GET', q('select is_active+0 from `user` where id=13')==u0, (r.status_code,loc(r)))
q('update `user` set is_active=1 where id=13')
r=sup.post('/supervisor/edit-productivity-log/8',{'unitsCompleted':1,'date':'2026-12-14','startTime':'08:00','endTime':'10:00'},page='/supervisor/panel'); rec('S13','sup1 EDITS other-project log 8', q('select units_completed from productivity where id=8')=='60', (r.status_code,loc(r)))
r=sup.post('/supervisor/subtask/9/members/add',{'employeeIds':8},page='/supervisor/panel'); rec('S14','sup1 adds own employee to other-project subtask 9', q('select count(*) from subtask_employee where subtask_id=9 and employee_id=8')=='0', (r.status_code,loc(r)))
r=sup.post('/supervisor/subtask/9/status',{'status':'CLOSED'},page='/supervisor/panel'); rec('S15','sup1 closes other-project subtask 9', q('select status from subtask where id=9') not in ('CLOSED',) , q('select * from subtask where id=9')[:80])
r=sup.post('/supervisor/subtask/9/supervisors/add',{'supervisorIds':4},page='/supervisor/panel'); rec('S16','sup1 adds self as supervisor of other-project subtask 9', q('select count(*) from supervisor_subtask where subtask_id=9 and supervisor_id=4')=='0', (r.status_code,loc(r)))
r=pm.get('/supervisor/delete-productivity-log/8'); rec('S17','pm1 DELETES other-project log 8 via GET', q('select count(*) from productivity where id=8')==n0, (r.status_code,loc(r)))
