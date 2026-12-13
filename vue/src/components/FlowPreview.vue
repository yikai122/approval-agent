<script setup lang="ts">
import { computed } from 'vue'
import type { WorkflowActivityPayload, WorkflowTransitionPayload } from '@/types'

const props = defineProps<{
  activities: WorkflowActivityPayload[]
  transitions: WorkflowTransitionPayload[]
  startNodeCode: string
}>()

const NODE_WIDTH = 170
const NODE_HEIGHT = 62
const LAYER_GAP = 70
const ROW_GAP = 44
const MARGIN = 24

interface Point {
  x: number
  y: number
}

const layout = computed(() => {
  const codes = props.activities.map((item) => item.nodeCode).filter(Boolean)
  const indexOf = new Map(codes.map((code, index) => [code, index]))
  const layers = new Map<string, number>()
  if (props.startNodeCode && indexOf.has(props.startNodeCode)) {
    layers.set(props.startNodeCode, 0)
  }
  const edges = props.transitions
    .filter((edge) => indexOf.has(edge.fromNodeCode) && indexOf.has(edge.toNodeCode))
    .sort((a, b) => (a.priority ?? 0) - (b.priority ?? 0))

  // 最长路径分层，最多迭代 N 次，环上节点保持已算出的层
  for (let round = 0; round < codes.length + 1; round += 1) {
    let changed = false
    for (const edge of edges) {
      const from = layers.get(edge.fromNodeCode)
      if (from === undefined) {
        continue
      }
      const target = Math.max(layers.get(edge.toNodeCode) ?? 0, from + 1)
      if (layers.get(edge.toNodeCode) !== target) {
        layers.set(edge.toNodeCode, target)
        changed = true
      }
    }
    if (!changed) {
      break
    }
  }

  // 未连通的节点按数组顺序补在最右侧
  let fallbackLayer = 0
  for (const code of codes) {
    if (!layers.has(code)) {
      layers.set(code, fallbackLayer)
      fallbackLayer += 1
    }
  }

  const rows = new Map<number, number>()
  const points = new Map<string, Point>()
  for (const code of codes) {
    const layer = layers.get(code) ?? 0
    const row = rows.get(layer) ?? 0
    rows.set(layer, row + 1)
    points.set(code, {
      x: MARGIN + layer * (NODE_WIDTH + LAYER_GAP),
      y: MARGIN + row * (NODE_HEIGHT + ROW_GAP),
    })
  }

  const maxLayer = Math.max(0, ...layers.values())
  const maxRow = Math.max(0, ...rows.values())
  return {
    points,
    layers,
    edges,
    width: MARGIN * 2 + (maxLayer + 1) * NODE_WIDTH + maxLayer * LAYER_GAP,
    height: MARGIN * 2 + maxRow * (NODE_HEIGHT + ROW_GAP) + (maxRow > 0 ? NODE_HEIGHT : NODE_HEIGHT),
  }
})

const nodes = computed(() =>
  props.activities
    .filter((activity) => activity.nodeCode)
    .map((activity) => {
      const point = layout.value.points.get(activity.nodeCode)
      return {
        activity,
        x: point?.x ?? 0,
        y: point?.y ?? 0,
      }
    }),
)

const edgePaths = computed(() =>
  layout.value.edges
    .map((edge, index) => {
      const from = layout.value.points.get(edge.fromNodeCode)
      const to = layout.value.points.get(edge.toNodeCode)
      if (!from || !to) {
        return null
      }
      const startX = from.x + NODE_WIDTH
      const startY = from.y + NODE_HEIGHT / 2
      const endX = to.x
      const endY = to.y + NODE_HEIGHT / 2
      const forward = endX > startX
      const path = forward
        ? `M ${startX} ${startY} C ${startX + 40} ${startY}, ${endX - 40} ${endY}, ${endX} ${endY}`
        : `M ${startX} ${startY} C ${startX + 60} ${startY + 80}, ${endX - 60} ${endY + 80}, ${endX} ${endY}`
      const labelX = forward ? (startX + endX) / 2 : (startX + endX) / 2
      const labelY = forward ? (startY + endY) / 2 - 8 : Math.max(startY, endY) + 44
      return {
        key: `${edge.fromNodeCode}-${edge.toNodeCode}-${index}`,
        path,
        label: edge.conditionType === 'ALWAYS' ? '' : edge.conditionType,
        labelX,
        labelY,
      }
    })
    .filter((item): item is NonNullable<typeof item> => item !== null),
)

function nodeClass(type: string): string {
  if (type === 'SUBMIT') {
    return 'node submit'
  }
  if (type === 'END') {
    return 'node end'
  }
  return 'node approval'
}
</script>

<template>
  <div class="flow-preview">
    <svg :width="layout.width" :height="layout.height" role="img" aria-label="流程图预览">
      <defs>
        <marker id="flow-arrow" markerWidth="10" markerHeight="10" refX="8" refY="3" orient="auto">
          <path d="M0,0 L0,6 L9,3 z" fill="#909399" />
        </marker>
      </defs>

      <g v-for="edge in edgePaths" :key="edge.key">
        <path :d="edge.path" class="edge" marker-end="url(#flow-arrow)" />
        <text v-if="edge.label" :x="edge.labelX" :y="edge.labelY" class="edge-label">
          {{ edge.label }}
        </text>
      </g>

      <g v-for="item in nodes" :key="item.activity.nodeCode" :transform="`translate(${item.x}, ${item.y})`">
        <rect :class="nodeClass(item.activity.nodeType)" width="170" height="62" rx="8" />
        <text x="12" y="24" class="node-code">{{ item.activity.nodeCode }}</text>
        <text x="12" y="46" class="node-name">{{ item.activity.name || '未命名节点' }}</text>
      </g>
    </svg>
    <p v-if="!nodes.length" class="empty">尚未配置节点</p>
  </div>
</template>

<style scoped>
.flow-preview {
  overflow: auto;
  padding: 8px;
  border: 1px solid var(--app-border);
  border-radius: 8px;
  background: #fafbfc;
}

.edge {
  fill: none;
  stroke: #b1b5bd;
  stroke-width: 1.4;
}

.edge-label {
  font-size: 11px;
  fill: #7a7f87;
}

.node rect {
  stroke-width: 1.4;
}

.node.submit rect {
  fill: #ecf5ec;
  stroke: #67a86b;
}

.node.approval rect {
  fill: #eef3fb;
  stroke: #6b8fc2;
}

.node.end rect {
  fill: #fbeeee;
  stroke: #c27a7a;
}

.node-code {
  font-size: 12px;
  font-weight: 600;
  fill: #303133;
}

.node-name {
  font-size: 11px;
  fill: #606266;
}

.empty {
  margin: 4px 0;
  color: #909399;
  font-size: 12px;
}
</style>
