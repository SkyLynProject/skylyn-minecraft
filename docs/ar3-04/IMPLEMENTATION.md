# 实现与约束

## 设计依据
实际查询用户上传设计库开发skill：ENG-11、ORG-02、ORG-09、ENG-13。见skill-lookups.json。冻结架构未修改。
L2现有OrganizationKnowledge是唯一组织事实发布/查询所有者；ActorInventory及原生实体装备仍是真实物品所有者；WarehouseLedger仍是仓库预约所有者。无新全局控制器、直接远程使用同伴物品或虚拟合并库存。

## 1. 实际持有与组件
`ActorInventory.assetSlots`观察36个实际背包格以及EquipmentSlot.values()的真实装备格。非空格逐一保存位置、注册物品ID、数量、损伤与最大耐久；空格由完整采样中的缺席表达。装备不是表现动画道具。无组件补丁的普通物品标PLAIN；有补丁的物品使用现有ItemStack.save(registries)进行描述性序列化；最多2048 UTF-16字符，超出时标OMITTED并留SHA-256摘要；编码异常标UNAVAILABLE。数量、物品及槽位仍保存。不是无限容量的精确组件仓库；不解析历史描述生成物品，组件摘要也不用于判断真实物品可互换。缓存使用ItemStack.matches对相同槽位状态复用描述，真实Minecraft中组件兼容与性能待测。
`Assets`独立于原Member.transferable，记录actor、generation、world tick、不可变slot列表、工具/装备能力标签、当前使命与执行ID、当次仍有效的单个仓库领取claim事实（claim/store/item/quantity/expires）。能力沿用原工具与装备判断，并非证明具备地点、材料、完整行为或授权。未复制全部仓库、运输、设施及掉落物预约；其他预约由原所有者管理。

## 2. 时态和查询
原grant成功后才activate新代次并观察；发布要求匹配活动代次、时间不倒退，撤权remove停止当前资格并保留最后事实。旧代次、无活动成员请求者或不满足访问谓词的查询被拒绝。CURRENT仅表示当前代次且在调用方时效内，非每tick实时；STALE为过期/失效，HISTORICAL为已离开或恢复的旧代次。历史查询需显式选择，不带当前可转移估计。新代次不能消费旧代次库存证据，必须真实重新采样。
可转移估计另有观察时间；仅在当前实际普通背包物品数量内发布，不含装备和特殊组件物品。持有/工作/领取预约变化或执行终端使旧估计失效；未变化的快照不会无限续期可转移估计。估计仍非预约；实际仓库withdrawal走原WarehouseLedger和原生操作检查。
Host `organizationAssets`将可访问成员限定为同一Group，并对实时查询核对live；历史仅来自本group持久化或成员曾经的观察。原requestMaterial利用OA判断成员实际持有及当前可转移量，仍须合法共享仓库、原授权及物资交付。没有实现点对点直接赠与。L1原覆盖度计算复用本次真实采样的装备能力；没有扩大目标策略，农业铁桶门槛保持原行为。各Actor可以通过本组现有宿主决策路径查询同伴事实；尚非独立对外SDK或玩家GUI。

## 3. 更新和存储
计划组原生库存核对时同时发布OA；实际执行终端后清除旧估计并重观；长任务每20tick起轮转采样，最迟40tick条件触发；grant、仍可合法观察的revoke、世界检查点也更新。无有效观察时拒绝/标失效，而非将未知当空背包。采样、组件编码在服务端线程；原组织checkpoint单IO线程写入不可变快照。既有每1200tick检查点与正常关闭机制不变；非正常关服可丢失末次检查点之后的事实。
OrganizationArchive schema 2把成员事实加到原skylyn-organization.bin，保留schema 1读取、CRC、8MiB文件限额和临时文件原子替换。历史只通过restoreHistory载入，不activate任何成员，不恢复可转移估计，不恢复使命、租约、claim或物品。正常恢复仍按原组织/sponsor/dimension/profile/anchor/radius身份及时间检查。
每组最多128个成员快照（现有全局运行Actor最多16），容量不足优先丢弃最旧非活动成员快照，记录OA_HISTORY_EVICTED；不因观察容量撤销游戏权限。每人最多48个非空槽位，特殊描述最大2048字符；文件超限写失败保留上次磁盘版本并由原checkpoint记录失败，未实现自动跨组压缩、分片或全部历史版本保留。旧schema迁移不表示可无备份回滚旧程序。

## 4. 证据
研究模式SKYLYN_STATE组记录oa_assets（成员/代次/观察时间/时态/持有总量/槽位/耐久/组件完整度标记/能力/当前工作/领取事实/独立可转移时间）；不将完整组件SNBT或自定义名称写入日志。OA_ASSETS_OBSERVED、OA_OBSERVATION_REJECTED、OA_MEMBERSHIP_UNAVAILABLE、OA_HISTORY_EVICTED用于诊断。增加的数据量、服务端采样开销和存档占用均需实机检验。快照与历史不可当作生产成果。
