const message = document.getElementById('message');
let csrfToken = '';
async function request(url, options = {}) {
  const headers = {'Content-Type':'application/json', ...options.headers};
  if (options.method && options.method !== 'GET') headers['X-CSRF-TOKEN'] = csrfToken;
  const response = await fetch(url,{...options,headers});
  if (response.redirected && response.url.includes('/login')) { location.assign('/login?expired'); throw new Error('Session expired'); }
  if (response.status === 401) { location.assign('/login?expired'); throw new Error('Session expired'); }
  if (!response.ok) throw new Error(`${response.status}: ${await response.text()}`);
  return response.status === 204 ? null : response.json();
}
function cell(row, text) { const td=document.createElement('td'); td.textContent=String(text ?? ''); row.append(td); return td; }
function actionCell(row, label, handler) {
  const td=document.createElement('td'); const button=document.createElement('button');
  button.type='button'; button.textContent=label; button.addEventListener('click',handler); td.append(button); row.append(td);
}
function showError(error) { message.textContent=error.message; }
async function refresh() {
  const [keys, policies, history] = await Promise.all([
    request('/admin/consumer-keys'),request('/admin/policies'),request('/admin/policies/history')
  ]);
  const keyRows=document.getElementById('keys'); keyRows.replaceChildren();
  for (const key of keys) {
    const row=document.createElement('tr'); cell(row,key.label); cell(row,key.prefix);
    cell(row,key.createdAt); cell(row,key.revokedAt ? 'Revoked' : 'Active');
    actionCell(row,key.revokedAt ? '—' : 'Revoke',async()=>{
      if (key.revokedAt || !confirm(`Revoke ${key.label}?`)) return;
      try { await request(`/admin/consumer-keys/${key.id}`,{method:'DELETE'}); await refresh(); } catch(e) { showError(e); }
    }); keyRows.append(row);
  }
  const policyRows=document.getElementById('policies'); policyRows.replaceChildren();
  for (const [path,policy] of Object.entries(policies).sort(([a],[b])=>a.localeCompare(b))) {
    const row=document.createElement('tr'); cell(row,path); cell(row,`${policy.maxRequests} / ${policy.windowSeconds}s`);
    cell(row,policy.updatedBy); cell(row,policy.updatedAt);
    actionCell(row,'Remove',async()=>{
      if (!confirm(`Remove policy for ${path}?`)) return;
      try { await request(`/admin/policies?path=${encodeURIComponent(path)}`,{method:'DELETE'}); await refresh(); } catch(e) { showError(e); }
    }); policyRows.append(row);
  }
  const historyRows=document.getElementById('history'); historyRows.replaceChildren();
  for (const change of history) {
    const row=document.createElement('tr'); cell(row,change.changedAt); cell(row,change.path);
    cell(row,change.action); cell(row,change.changedBy);
    actionCell(row,'Restore',async()=>{
      if (!confirm(`Restore the state before change ${change.id}?`)) return;
      try { await request(`/admin/policies/rollback/${change.id}`,{method:'POST'}); await refresh(); } catch(e) { showError(e); }
    }); historyRows.append(row);
  }
}
async function init() {
  try { csrfToken=(await request('/auth/csrf')).token; await refresh(); } catch(e) { showError(e); }
  document.getElementById('keyForm').addEventListener('submit',async event=>{
    event.preventDefault(); message.textContent='';
    try {
      const result=await request('/admin/consumer-keys',{method:'POST',body:JSON.stringify({label:document.getElementById('keyLabel').value})});
      document.getElementById('secretText').textContent=result.secret;
      document.getElementById('newSecret').hidden=false;
      event.target.reset(); await refresh();
    } catch(e) { showError(e); }
  });
  document.getElementById('policyForm').addEventListener('submit',async event=>{
    event.preventDefault(); message.textContent='';
    try {
      const path=document.getElementById('policyPath').value;
      const body={maxRequests:Number(document.getElementById('policyMax').value),windowSeconds:Number(document.getElementById('policyWindow').value)};
      await request(`/admin/policies?path=${encodeURIComponent(path)}`,{method:'PUT',body:JSON.stringify(body)});
      event.target.reset(); await refresh();
    } catch(e) { showError(e); }
  });
}
init();
