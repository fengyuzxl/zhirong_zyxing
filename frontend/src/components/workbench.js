export const origins = { SYSTEM_WORKFLOW: '系统流程数据', IMPORTED_FILE: '导入数据', MANUAL_ENTRY: '手工数据', SIMULATED_SCENARIO: '模拟经营情景', DEMO_SEED: '模拟经营情景' }
export const money = n => new Intl.NumberFormat('zh-CN', { style: 'currency', currency: 'CNY' }).format(Number(n || 0))
export function csvCell(value) {
  let text = String(value ?? '')
  if (/^[\s]*[=+\-@]/.test(text)) text = "'" + text
  return '"' + text.replaceAll('"', '""') + '"'
}
export function downloadCsv(name, columns, rows) {
  const text = '\uFEFF' + [columns.map(x => csvCell(x.label)).join(','), ...rows.map(row => columns.map(x => csvCell(row[x.key])).join(','))].join('\r\n')
  const url = URL.createObjectURL(new Blob([text], { type: 'text/csv;charset=utf-8' }))
  const a = document.createElement('a'); a.href = url; a.download = name; a.click()
  setTimeout(() => URL.revokeObjectURL(url), 1000)
}
export function ageDays(date, today = new Date()) {
  if (!date) return null
  const due = new Date(String(date).slice(0, 10) + 'T00:00:00')
  const now = new Date(today.getFullYear(), today.getMonth(), today.getDate())
  return Number.isNaN(due.getTime()) ? null : Math.floor((now - due) / 86400000)
}
export function loanSchedule(principal, annualRate, months, method = 'equal') {
  if (!(principal > 0) || !(months > 0 && months <= 360) || annualRate < 0 || !Number.isFinite(annualRate)) return []
  const rate = annualRate / 12, n = Math.floor(months)
  const fixed = rate ? principal * rate / (1 - Math.pow(1 + rate, -n)) : principal / n
  let balance = principal
  return Array.from({ length: n }, (_, i) => {
    const interest = balance * rate
    const capital = i === n - 1 ? balance : method === 'capital' ? principal / n : fixed - interest
    balance = Math.max(0, balance - capital)
    return { period: i + 1, principal: +capital.toFixed(2), interest: +interest.toFixed(2), payment: +(capital + interest).toFixed(2), balance: +balance.toFixed(2) }
  })
}
