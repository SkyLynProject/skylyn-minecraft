# 本地执行端交接（不是代码开发任务）

H为源码候选；I～L仍在开发，维护者不需现在进行实机测试。应用本次H增量补丁时须先运行其apply_s01_h.py的默认只读检查，确认通过后使用--apply。遇到未知修改、编译错误或真实Host问题，保存错误/冲突与真实源码，交回本聊天处理，不由本地执行端自主重写行为。

L统一验收仍使用固定16 FULL、seed19970823、world_spawn、radius24、24000 measured ticks，正常独立测试服；沿现有playability_suite参数，不增加1/4/8差分或扩大权限。

测试完成后，suite自动生成输出目录 evidence.zip。若进程被强行终止或后续原始日志增长，本地执行Agent从该次实际suite输出目录调用：
```
python tools/s01_field_export.py --suite "<该次 suite 输出目录>" --output "<新文件路径>/s01-field.zip"
```
直接提供实际生成的ZIP路径。核对FIELD_MANIFEST、同次build-receipt及run manifest的哈希，不替换旧证据，不将未确认值写成PASS。不要归档游戏实例或世界存档，不要求维护者手动挑选文件。
