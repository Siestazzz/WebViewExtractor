# Fragment 静态契约缓存独立审查

审查日期：2026-12-12。基线：`9fde3d197fb7b747ff4769887770e55525952b0f`。审查对象是当前未提交的 `FragmentTransactions.java`、`FragmentContractEquivalenceFixture.java` 及其自测入口接线；另按要求只读通用索引热点。未读取 App 反编译代码或漏洞资料，未修改生产源码。本记录由独立子 agent 完成；实际模型标识无法由任务称谓验证。

## 结论与发现

没有发现需要修正的语义差异。对非 null 的完整签名字符串，四个谓词与 HEAD 的接受集合严格相同，因此这项改动本身不会减少这些谓词原有的能力召回。这个判断是有限契约集合的等价判断，不是对真实 App 分析全覆盖或分析器总体召回率的保证。

- 三个框架前缀没有变化。每个前缀的 commit 仍为四种完整签名，remove、show 各一种，add/replace 各三种参数形状，返回类型与 owner 均保持完整精确匹配。
- `OPERATIONS` 恰为 add/replace、commit、remove 的并集；show 仍仅属于 fluent，未意外加入 operation。实际集合大小依次为 12、3、3、33。
- 原来每次调用内生成的常量签名现在于类初始化生成一次。临时 HashSet 没有泄露，最终集合通过 `Set.copyOf` 发布并由 final 字段持有；不含 APK、调用点、接收对象或分析上下文状态，不存在跨分析共享上下文污染。
- manager/begin 代码未变化。修改未触及接收对象解析、继承解析、预算和后续传播逻辑。
- null 输入在旧、新四个谓词中均抛出 NullPointerException；不承诺异常栈位置或消息文本相同。

## 已执行验证

在临时目录用 javac 编译当前通用契约类、当前 fixture 及独立小型驱动，再运行 java；未依赖 App 输入，也未修改仓库内测试或生产源码。

1. 对 fixture 内冻结实现与 `git show HEAD:src/main/java/org/example/FragmentTransactions.java` 的类体去空白比较，结果完全相同，避免把错误的新实现当作旧基线。
2. 原 fixture 差分运行通过：`FragmentContractEquivalenceFixture PASS: 2592 full signatures`。输入为四类命名空间 × 三种 owner × 九种方法名 × 六种参数形状 × 四种返回类型，逐条比较四个谓词。
3. 独立驱动确认集合大小 `12,3,3,33`，四个谓词的 null 异常行为一致，四个发布集合均拒绝 add（UnsupportedOperationException）。
4. 静态检查确认 CapabilitySelfTest.main 已调用该 fixture，因此现有 capabilitySelfTest / check 任务会运行它。

fixture 同时覆盖全部原有合法签名和大量错误 owner、错误方法/参数/返回值组合。它没有测试跨框架参数混搭、任意 Unicode、随机畸形串、空串、并发或实际 DEX 集成；但逐式审查表明旧、新接受集合均仅由相同字符串常量组成，其余非 null 字符串均返回 false。fixture 内保留但未调用的 manager/begin 冻结方法不构成对其测试覆盖的证据。未执行全工程 Gradle 检查或真实 App 复测；其结果应由主任务另行报告。没有性能基准数据，不据此声称具体加速比例。

## 通用索引热点建议（后续独立变更）

只读查看 `CapabilityIndex.discoverKeyedRegistries` 末尾及 `subtype`。当前末尾对 classes × carriers 调用 subtype；subtype 虽缓存 type/base 结果，首次不同 base 查询仍反复遍历同一类型层次并进行 descriptor 转类名。采样栈与此机制相符，但采样本身不证明所有时间均消耗于此。

建议下一轮单独评估以下等价改动，本轮保持 FragmentTransactions 变更冻结：

- 最小调整：在 subtype 单次节点处理中把 `cls(c.getSuperclass())` 保存到局部变量，避免同一节点重复转换；接口转换也可在索引实例内预生成父类型邻接表。后者必须包含 classes 与 platformParents 的现有回退规则，且只在层次数据完成构建后生成，不使用跨 APK 静态缓存。
- 对 discoverKeyedRegistries 的末尾，可对每个 type 遍历一次完整父类型闭包，遇到任一 carrier 即加入 bindingObjects，而不是对每个 carrier 重走 subtype。须保留 type 自身命中、接口、多重路径、缺失类的 platformParents 回退及环路 seen 去重；carriers 为空应直接跳过。由于这里只消费“是否存在任一 carrier”，存在性结果与原双循环一致。不要添加深度或数量截断，否则可能降低召回。
- 单纯交换两个循环或把 subtype(type,carrier) 外提为一个布尔值并不等价地消除成本：它依赖两个循环变量。应先以合成层次图验证自反、接口、平台回退、环和无匹配，再做独立性能比较。若共享 subtype 缓存填充行为改变，需检查其它消费者仅依赖结果而不依赖预热时序；不要同时改预算语义。

当前契约缓存无需修正；以上索引建议没有实施，也没有被本次运行验证。

对主任务提出的“反向父类/接口图 + carriers 多源遍历”方案，数学上同样等价，且可避免为笛卡尔积生成 subtypeCache 条目：原条件是存在 carrier，使 type 沿父边可达 carrier；反图从全部 carrier 出发可达的 type 正是该集合。建图必须覆盖 classes 的父类/接口边、缺失类的 platformParents 边及所有外部端点；不可仅保留 classes 内部边，否则会丢失平台桥接。节点存在于 classes 时只采用其 APK 类定义，不能叠加同名 platformParents 边；节点不存在时才采用平台回退。多源初始 visited 应包含 carriers，以保留零步自反可达，输出再取 visited 与 classes 的交集；全程去重支持环、菱形接口及多个 carrier。反图的节点范围应包含 classes、platformParents 的键和值及 carriers，不得按包名筛除。空 carriers 输出为空。该建议是静态等价审查，尚无实现或运行验证；后续测试至少覆盖多接口、环、缺失平台桥接、APK 同名覆盖平台、自反命中和无匹配。
