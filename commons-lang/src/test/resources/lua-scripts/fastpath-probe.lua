-- 回归探针: 验证 IOUtils 对"带路径 classpath 资源"走 classLoader 精确寻址快路径
-- (对应 AuthUtils.<clinit> 读 /lua-scripts/spring-security-multi-auth.lua 的真实场景)
return "fastpath-probe"
