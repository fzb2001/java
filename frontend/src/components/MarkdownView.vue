<script setup lang="ts">
import { computed } from 'vue'
import MarkdownIt from 'markdown-it'
import DOMPurify from 'dompurify'

/**
 * Markdown 渲染
 * <p>
 * 回答由模型直出，格式由它自己用 markdown 组织，所以前端必须能渲染。
 * 两道防护：markdown-it 关闭内嵌 HTML，输出再过一遍 DOMPurify，
 * 避免模型输出（或用户输入被模型带回）里的脚本被执行。
 */
const props = defineProps<{ content: string }>()

const md = new MarkdownIt({ html: false, linkify: true, breaks: true })

// 外链一律新窗口打开，并断掉 opener，防止被反向控制
DOMPurify.addHook('afterSanitizeAttributes', (node) => {
  if (node.tagName === 'A') {
    node.setAttribute('target', '_blank')
    node.setAttribute('rel', 'noopener noreferrer')
  }
})

const html = computed(() => DOMPurify.sanitize(md.render(repairHeadings(props.content || ''))))

/**
 * 修复「标题与正文粘在一行」的小模型痕迹
 * <p>
 * 1.5B 级模型常写成 `### 结论和建议根据执行结果，CPU 95%…`，
 * 渲染后整段会变成一个大号加粗标题。这里只做降级（去掉 # 标记、保留文字），
 * 不改写、不删减任何内容：看着像标题才留标题，否则按正文段落渲染。
 */
function repairHeadings(text: string): string {
  return text
    .split('\n')
    .map((line) => {
      const match = line.match(/^(#{1,6})\s+(.+)$/)
      if (!match) return line
      const body = match[2]
      const glued = body.length > 24 || /[。！？；]/.test(body) || /\d+\.\s/.test(body)
      return glued ? body : line
    })
    .join('\n')
}
</script>

<template>
  <!-- eslint-disable-next-line vue/no-v-html -- 内容已过 DOMPurify -->
  <div class="markdown" v-html="html" />
</template>

<style scoped>
.markdown {
  font-size: 14px;
  line-height: 1.75;
  color: var(--text, #0f172a);
  word-break: break-word;
}

.markdown :deep(> *:first-child) {
  margin-top: 0;
}

.markdown :deep(> *:last-child) {
  margin-bottom: 0;
}

.markdown :deep(h1),
.markdown :deep(h2),
.markdown :deep(h3),
.markdown :deep(h4) {
  margin: 18px 0 8px;
  font-weight: 650;
  line-height: 1.4;
}

.markdown :deep(h1) {
  font-size: 17px;
}

.markdown :deep(h2) {
  font-size: 16px;
}

.markdown :deep(h3) {
  font-size: 15px;
}

.markdown :deep(p) {
  margin: 8px 0;
}

.markdown :deep(ul),
.markdown :deep(ol) {
  margin: 8px 0;
  padding-left: 22px;
}

.markdown :deep(li) {
  margin: 3px 0;
}

.markdown :deep(strong) {
  font-weight: 650;
}

.markdown :deep(a) {
  color: var(--brand-1, #6366f1);
  text-decoration: underline;
  text-underline-offset: 2px;
}

.markdown :deep(code) {
  padding: 1px 5px;
  border-radius: 5px;
  background: #f1f3f9;
  font-family: 'JetBrains Mono', 'Cascadia Code', Consolas, monospace;
  font-size: 12.5px;
}

.markdown :deep(pre) {
  margin: 10px 0;
  padding: 12px 14px;
  border-radius: 10px;
  background: #0f172a;
  overflow-x: auto;
}

.markdown :deep(pre code) {
  padding: 0;
  background: transparent;
  color: #e2e8f0;
  font-size: 12.5px;
  line-height: 1.6;
}

.markdown :deep(blockquote) {
  margin: 10px 0;
  padding: 2px 12px;
  border-left: 3px solid var(--border, #e6e9f2);
  color: var(--text-2, #475569);
}

.markdown :deep(table) {
  width: 100%;
  margin: 10px 0;
  border-collapse: collapse;
  font-size: 13px;
  font-variant-numeric: tabular-nums;
}

.markdown :deep(th),
.markdown :deep(td) {
  padding: 7px 10px;
  border: 1px solid var(--border, #e6e9f2);
  text-align: left;
}

.markdown :deep(th) {
  background: #f7f8fc;
  font-weight: 600;
  color: var(--text-2, #475569);
}

.markdown :deep(hr) {
  margin: 14px 0;
  border: none;
  border-top: 1px solid var(--border, #e6e9f2);
}
</style>
