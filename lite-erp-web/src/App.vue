<template>
  <!-- 按需引入后不再有 app.use(ElementPlus)，中文语言包改由 ConfigProvider 提供 -->
  <el-config-provider :locale="zhCn">
    <router-view />
  </el-config-provider>
</template>

<script setup>
import zhCn from 'element-plus/es/locale/lang/zh-cn'
</script>