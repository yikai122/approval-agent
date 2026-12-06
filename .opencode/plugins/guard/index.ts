import { Plugin } from "@opencode/plugin"

/**
 * 高风险命令守卫。
 *
 * 通过 permission 的 evaluate hook，在命令真正执行前把匹配到的操作改为 deny。
 * 只拦截明确的破坏性命令，避免误伤日常开发。
 */

const DANGEROUS: Array<{ pattern: RegExp; reason: string }> = [
  { pattern: /\brm\s+(-[a-zA-Z]*[rf][a-zA-Z]*\s+)+(\/|~|\*|\.)(\s|$)/, reason: "递归删除根目录/家目录/当前目录" },
  { pattern: /\brm\s+-rf\s+[a-zA-Z]:[\\/]/i, reason: "递归删除盘符路径" },
  { pattern: /\bdel\s+\/[fsq]\b.*[a-zA-Z]:\\/i, reason: "强制删除盘符路径" },
  { pattern: /\bformat\s+[a-zA-Z]:/i, reason: "格式化磁盘" },
  { pattern: /\bgit\s+push\b.*(\s--force\b|\s-f\b)/, reason: "强制推送会改写远端历史" },
  { pattern: /\bgit\s+reset\s+--hard\b/, reason: "硬重置会丢失未提交改动" },
  { pattern: /\bgit\s+clean\s+-[a-zA-Z]*[fdx]/, reason: "git clean 会删除未跟踪文件" },
  { pattern: /\bgit\s+filter-branch\b|\bgit\s+filter-repo\b/, reason: "改写 Git 历史" },
  { pattern: /\bdocker(-|\s+)compose\s+down\b.*(\s-v\b|\s--volumes\b)/, reason: "会删除数据卷" },
  { pattern: /\bdocker\s+volume\s+rm\b/, reason: "删除 Docker 数据卷" },
  { pattern: /\b(drop\s+database|drop\s+table|truncate\s+table)\b/i, reason: "破坏性数据库操作" },
  { pattern: /\bcurl\b[^|]*\|\s*(sh|bash)\b/, reason: "下载并直接执行远程脚本" },
  { pattern: /\b(iwr|invoke-webrequest)\b[^|]*\|\s*(iex|invoke-expression)\b/i, reason: "下载并直接执行远程脚本" },
  { pattern: /\bnpm\s+publish\b|\bpnpm\s+publish\b|\byarn\s+publish\b/, reason: "发布包需要人工确认" },
]

function matched(command: string): string | undefined {
  for (const rule of DANGEROUS) {
    if (rule.pattern.test(command)) return rule.reason
  }
  return undefined
}

export default Plugin.define({
  id: "approval-agent.guard",
  async setup(ctx) {
    await ctx.permission.hook("evaluate", (event) => {
      if (event.action !== "shell") return

      for (const resource of event.resources) {
        const reason = matched(resource)
        if (reason) {
          event.effect = "deny"
          event.message = `高风险命令已拦截：${reason}\n命令：${resource}`
          return
        }
      }
    })
  },
})
