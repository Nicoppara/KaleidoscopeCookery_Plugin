# 虚空侵蚀和薄荷

停服替换模块后重新启动。已自定义末地配置的服务器可保留原文件，在 `plugins/CraftEngine/resources/kaleidoscope_end/configuration/effect.yml` 现有的 `kaleidoscope_end:void_combat` 下找到 `kaleidoscope_end:source`，与 `void_echo_radius` 同级添加以下四项。缺项时也会使用这些默认值。

```yaml
    void_erosion_survival_chance: 0.25
    void_erosion_consume_on_save: true
    void_erosion_bypass_chance: 0.25
    mint_damage_multiplier: 0.6
```

- 普通致命伤有 25% 的概率保留半颗心，成功时消耗虚空侵蚀。把第一项设为 0 可禁用保命，第二项设为 false 可允许重复保命。
- 每次攻击有 25% 的概率穿透护甲和抗性。第三项设为 0 可禁用穿透。
- 薄荷默认承受 60% 的伤害。改为 0.2 恢复模组的 80% 减伤，改为 1 可关闭减伤。
- 概率与倍率取值为 0 到 1。调整食用时获得效果的概率，请修改对应食物的 `probability`。
- 强制击杀、虚空伤害和直接清零生命值不会触发虚空侵蚀保命。
