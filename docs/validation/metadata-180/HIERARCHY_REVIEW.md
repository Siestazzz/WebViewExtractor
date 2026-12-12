# 层次可达性优化独立审查

日期：2026-12-12。审查范围：未提交的 HierarchyReachability.java、CapabilityIndex.discoverKeyedRegistries 末尾一行替换、HierarchyReachabilityFixture.java 和自测接线。只读取通用源码和合成测试，未读取 App 输入或漏洞资料，未修改生产源码。

## 结论

在正常索引生命周期内，未发现需要修正的召回差异。新实现与原逐 type × carrier 的 subtype 查询并集具有相同图可达性；本轮可以保留该实现。结论以图已加载、缓存与图一致为前提，不声称对人工污染缓存、并发修改图或真实 App 全覆盖等价。

对原图定义边 child → parent：classes 中存在的节点只采用该 ClassDef 的 superclass/interfaces，否则采用 platformParents。原输出为 classes 中可以沿零条或多条父边抵达任意 carrier 的节点；新实现构造全部反向边，从全部 carrier 出发求闭包，再与 classes 键集合求交。逐边对应和路径反转给出两个方向的包含关系，故输出集合相等。

## 已核对的边界

- APK 类优先：platformParents 的同名节点在 classes 中存在时，其平台边被跳过，与 subtype 的 classes.get 分支一致。
- 平台桥接：平台父边不要求端点位于 classes，APK → 缺失平台类 → 平台父类路径仍可反向抵达 APK 类。
- 多接口、菱形、重复边使用 children 集合保存；没有深度、数量或包名剪枝。
- visited 保证环终止；base 初始入队使自反可达成立，即使它没有父边或反向子边。
- absent base 只有确实存在指向它的父边时才产生后代；输出过滤 classes，因此平台自身不会被误当作 APK bindingObject。
- 空 bases 立即返回空集合。返回结果只被 addAll 消费，不依赖迭代顺序。原 bindingObjects 的其它内容和 keyedRegistryWrites 不变。
- 缓存没有参与建图。生产 read() 先加载平台及全部 classes，再进行 subtype 查询；全仓源码搜索显示 subtypeCache 仅由 subtype 写入，测试可 clear。新实现不预热这些 pair，后续 subtype 查询仍按相同算法惰性计算，改变的是时间/内存，不是图答案。

若复用同一 CapabilityIndex 再修改 classes/platformParents，旧 subtypeCache 可能已过期，而新函数计算当前图，二者不保证相同。原缓存键是 type + "|" + base，若允许类型名包含该分隔符，理论上还可能存在键碰撞；新实现不继承这些错误结果。本次不把“与任意既存缓存内容逐位相等”作为语义承诺。生产类型名、图不变性和缓存一致性是原 subtype 本身已有的使用前提；若未来支持索引增量更新或异常命名，应另行处理缓存失效/键结构。

null classes 值、null 类型/interface、null bases 元素等任意损坏 map 输入不在现有构建路径契约内；本次未证明与旧实现异常时机完全相同。新函数没有新增 deadline 或裁剪；原末尾双循环也没有 deadline 检查。本次不声称严格墙钟耗时等价。

## 验证与局限

独立用临时 Java 驱动调用当前已编译的 HierarchyReachabilityFixture，结果：

`HierarchyReachabilityFixture PASS: differential subtype union, platform bridge, shadowing, diamonds, cycles, absent/self/empty bases`

fixture 用原 CapabilityIndex.subtype 的查询并集作为 oracle，覆盖平台桥接、APK 覆盖、接口菱形、平台环、缺失与自身 base、空集合，以及固定种子 71523 的 120 节点随机有向图、40 组双 base 差分。随机图加入后清空 subtypeCache，避免基线缓存过期。另有显式桥接正断言和覆盖负断言。CapabilitySelfTest.main 已接入该 fixture；主任务运行日志也包含该 PASS。

该独立运行复用了主任务已编译的 main/test classes，未声称另行完整重编译或完成全工程检查。首次临时驱动因过宽依赖 classpath 自动发现无关 Glide 注解处理器而失败；随后限定 dexlib2/guava/gson/soot/failureaccess 并禁用注解处理，编译与运行均成功，此问题不来自被审源码。

测试没有穷举全部图，也未专门测试 stale cache、含分隔符类型名、null 损坏输入、并发修改或真实 App。生产语义结论主要来自图反转证明与实际构建生命周期审查，合成差分是回归证据。没有独立性能基准，不能宣称具体加速倍数或真实 App 能力全覆盖。

无需修正本轮生产源码。可选后续测试改进是在同一 fixture 加入无父 APK 根类及空 classes、非空 platformParents 的显式例子；这些情形已由实现与证明覆盖，不构成本轮阻塞。
