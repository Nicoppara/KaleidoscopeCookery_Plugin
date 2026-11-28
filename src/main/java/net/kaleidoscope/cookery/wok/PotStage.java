package net.kaleidoscope.cookery.wok;

enum PotStage {
    IDLE(0),
    COOKING(1),
    DONE(2),
    BURNT(3);

    // 存档编号沿用旧版，调整枚举顺序时不移动这些编号
    final int saveId;

    PotStage(int saveId) {
        this.saveId = saveId;
    }

    static PotStage fromSaveId(int id) {
        return switch (id) {
            case 1 -> COOKING;
            case 2 -> DONE;
            case 3 -> BURNT;
            default -> IDLE;
        };
    }
}
