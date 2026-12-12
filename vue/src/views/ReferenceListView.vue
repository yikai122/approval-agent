<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { fetchBudget, fetchInvoices, fetchPolicies, fetchVendors } from '@/api/reference'
import { useViewportWidth } from '@/composables/useViewportWidth'
import type { RefBudgetView, RefInvoiceView, RefPolicyView, RefVendorView } from '@/types'

const width = useViewportWidth()
const isNarrow = computed(() => width.value < 1200)

const activeTab = ref('vendors')
const loading = ref(false)

const vendorKeyword = ref('')
const vendors = ref<RefVendorView[]>([])

const invoiceVendorId = ref<number | undefined>()
const invoices = ref<RefInvoiceView[]>([])

const budgetDeptId = ref<number | undefined>()
const budgetPeriod = ref('2026-Q4')
const budget = ref<RefBudgetView | null>(null)

const policyCode = ref('')
const policies = ref<RefPolicyView[]>([])

async function loadVendors() {
  loading.value = true
  try {
    vendors.value = await fetchVendors(vendorKeyword.value || undefined)
  } catch (error) {
    ElMessage.error((error as Error).message)
  } finally {
    loading.value = false
  }
}

async function loadInvoices() {
  if (!invoiceVendorId.value) {
    ElMessage.warning('请输入供应商 ID')
    return
  }
  loading.value = true
  try {
    invoices.value = await fetchInvoices(invoiceVendorId.value)
  } catch (error) {
    ElMessage.error((error as Error).message)
  } finally {
    loading.value = false
  }
}

async function loadBudget() {
  if (!budgetDeptId.value) {
    ElMessage.warning('请输入部门 ID')
    return
  }
  loading.value = true
  try {
    budget.value = await fetchBudget(budgetDeptId.value, budgetPeriod.value)
  } catch (error) {
    ElMessage.error((error as Error).message)
  } finally {
    loading.value = false
  }
}

async function loadPolicies() {
  loading.value = true
  try {
    policies.value = await fetchPolicies(policyCode.value || undefined)
  } catch (error) {
    ElMessage.error((error as Error).message)
  } finally {
    loading.value = false
  }
}

onMounted(loadVendors)
</script>

<template>
  <el-card shadow="never" class="page">
    <el-tabs v-model="activeTab">
      <el-tab-pane label="供应商" name="vendors">
        <div class="toolbar">
          <el-input
            v-model="vendorKeyword"
            placeholder="按名称搜索"
            clearable
            class="search"
            @keyup.enter="loadVendors"
          />
          <el-button :loading="loading" @click="loadVendors">查询</el-button>
        </div>
        <el-table v-loading="loading" :data="vendors" size="small" border>
          <el-table-column prop="vendorCode" label="编码" width="120" />
          <el-table-column prop="name" label="供应商名称" min-width="220" />
          <el-table-column prop="normalizedName" label="归一化名称" min-width="160" />
          <el-table-column v-if="!isNarrow" prop="status" label="状态" width="80">
            <template #default="{ row }">{{ row.status === 0 ? '启用' : '停用' }}</template>
          </el-table-column>
          <el-table-column v-if="!isNarrow" prop="isSynthetic" label="合成" width="80">
            <template #default="{ row }">{{ row.isSynthetic ? '是' : '否' }}</template>
          </el-table-column>
        </el-table>
      </el-tab-pane>

      <el-tab-pane label="历史发票" name="invoices">
        <div class="toolbar">
          <el-input-number v-model="invoiceVendorId" :min="1" placeholder="供应商 ID" />
          <el-button :loading="loading" @click="loadInvoices">查询</el-button>
        </div>
        <el-table v-loading="loading" :data="invoices" size="small" border>
          <el-table-column prop="invoiceNo" label="发票号" min-width="160" />
          <el-table-column prop="amount" label="金额" width="130">
            <template #default="{ row }">{{ Number(row.amount).toFixed(2) }}</template>
          </el-table-column>
          <el-table-column prop="currency" label="币种" width="80" />
          <el-table-column prop="invoiceDate" label="开票日期" width="120" />
          <el-table-column prop="status" label="状态" width="100" />
        </el-table>
      </el-tab-pane>

      <el-tab-pane label="部门预算" name="budgets">
        <div class="toolbar">
          <el-input-number v-model="budgetDeptId" :min="1" placeholder="部门 ID" />
          <el-input v-model="budgetPeriod" placeholder="期间，如 2026-Q4" class="period" />
          <el-button :loading="loading" @click="loadBudget">查询</el-button>
        </div>
        <el-descriptions v-if="budget" :column="2" border>
          <el-descriptions-item label="部门 ID">{{ budget.deptId }}</el-descriptions-item>
          <el-descriptions-item label="期间">{{ budget.periodCode }}</el-descriptions-item>
          <el-descriptions-item label="预算总额">{{ Number(budget.totalAmount).toFixed(2) }}</el-descriptions-item>
          <el-descriptions-item label="已使用">{{ Number(budget.usedAmount).toFixed(2) }}</el-descriptions-item>
          <el-descriptions-item label="版本">{{ budget.versionNo }}</el-descriptions-item>
          <el-descriptions-item label="状态">{{ budget.status === 0 ? '生效' : '停用' }}</el-descriptions-item>
        </el-descriptions>
        <el-empty v-else-if="!loading" description="未查到预算记录" />
      </el-tab-pane>

      <el-tab-pane label="制度" name="policies">
        <div class="toolbar">
          <el-input v-model="policyCode" placeholder="制度编码，留空查全部" clearable class="search" />
          <el-button :loading="loading" @click="loadPolicies">查询</el-button>
        </div>
        <el-table v-loading="loading" :data="policies" size="small" border>
          <el-table-column prop="policyCode" label="编码" width="140" />
          <el-table-column prop="title" label="标题" min-width="220" />
          <el-table-column prop="versionNo" label="版本" width="80" />
          <el-table-column prop="effectiveFrom" label="生效起" width="120" />
          <el-table-column v-if="!isNarrow" prop="effectiveTo" label="生效止" width="120" />
          <el-table-column v-if="!isNarrow" prop="sourceName" label="来源" width="140" />
        </el-table>
      </el-tab-pane>
    </el-tabs>
  </el-card>
</template>

<style scoped>
.page {
  border-radius: 12px;
}

.toolbar {
  display: flex;
  gap: 12px;
  margin-bottom: 12px;
  flex-wrap: wrap;
}

.search {
  width: 260px;
}

.period {
  width: 160px;
}
</style>
