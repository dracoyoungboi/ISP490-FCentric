import { describe, it } from "node:test";
import assert from "node:assert/strict";
import { DSS_PRESETS, simulateDssItem } from "./dssFormula.js";

const baseConfig = {
  mode: "GLOBAL_PRESET",
  globalPresetCode: DSS_PRESETS.PRESET_01_STANDARD,
  serviceLevelZ: 1.65,
  cycleDaysT: 14,
  peakGrowthPercentG: 30,
  peakCampaignDays: 14,
  leanBufferDaysB: 3,
  phaseOutRemainingDays: 15,
  defaultLeadTimeAvg: 5,
  defaultLeadTimeMax: 7,
};

describe("dssFormula", () => {
  it("tính đúng công thức Chuẩn (PRESET_01_STANDARD)", () => {
    const out = simulateDssItem(
      {
        abcClass: "B",
        avgDailyDemand: 3,
        maxDailyDemand: 5,
        demandStdDev: 1,
        leadTimeAvg: 4,
        leadTimeMax: 6,
        onHand: 12,
        outgoing: 2,
        incoming: 0,
        ftu: 10,
      },
      baseConfig,
    );
    // SS = ceil(1.65 * 1 * 2) = 4, ROP = ceil(3*4 + 4) = 16, Q = ceil(3*(14 + 4) + 4 - 10) = 48
    assert.equal(out.availableOnHand, 10);
    assert.equal(out.safetyStock, 4);
    assert.equal(out.reorderPoint, 16);
    assert.equal(out.suggestedOrderQty, 48);
    assert.equal(out.urgencyLevel, "CRITICAL");
  });

  it("tính đúng công thức Cao điểm (PRESET_02_PEAK) và Tinh gọn (PRESET_03_LEAN)", () => {
    const peak = simulateDssItem(
      {
        abcClass: "A",
        avgDailyDemand: 2,
        maxDailyDemand: 5,
        leadTimeAvg: 4,
        leadTimeMax: 6,
        onHand: 20,
        outgoing: 0,
        incoming: 0,
        ftu: 20,
      },
      { ...baseConfig, globalPresetCode: DSS_PRESETS.PRESET_02_PEAK },
    );
    // SS = 30 - 8 = 22, D_target = 2.6, ROP = ceil(2.6*6 + 22) = 38, Q = ceil(2.6*(14 + 6) + 22 - 20) = 54
    assert.equal(peak.safetyStock, 22);
    assert.equal(peak.reorderPoint, 38);
    assert.equal(peak.suggestedOrderQty, 54);

    const lean = simulateDssItem(
      {
        abcClass: "C",
        avgDailyDemand: 4,
        leadTimeAvg: 5,
        onHand: 30,
        outgoing: 0,
        incoming: 0,
        ftu: 30,
      },
      { ...baseConfig, mode: "BY_ABC_CLASS" },
    );
    // ABC = C -> LEAN: SS = 4*3 = 12, ROP = 4*5 + 12 = 32, Q = 4*(14 + 5) + 12 - 30 = 58
    assert.equal(lean.appliedPreset, DSS_PRESETS.PRESET_03_LEAN);
    assert.equal(lean.safetyStock, 12);
    assert.equal(lean.reorderPoint, 32);
    assert.equal(lean.suggestedOrderQty, 58);
  });

  it("khóa tạo PR và tính ExcessStock từ tồn khả dụng tại kho khi Ngừng nhập (PRESET_04_PHASE_OUT)", () => {
    const po = simulateDssItem(
      {
        abcClass: "C",
        avgDailyDemand: 2,
        onHand: 50,
        outgoing: 0,
        incoming: 10,
        ftu: 60,
      },
      { ...baseConfig, globalPresetCode: DSS_PRESETS.PRESET_04_PHASE_OUT },
    );
    // excessStock tính từ availableOnHand (50 - 30 = 20), không cộng hàng đang về chưa nhập kho
    assert.equal(po.safetyStock, 0);
    assert.equal(po.reorderPoint, 0);
    assert.equal(po.suggestedOrderQty, 0);
    assert.equal(po.availableOnHand, 50);
    assert.equal(po.excessStock, 20);
    assert.equal(po.prCreationLocked, true);
    assert.equal(po.needsReorder, false);
    assert.equal(po.flashSaleRecommended, true);
  });

  it("không trừ trùng incoming đã tính trong FTU và dùng availableOnHand cho DOI", () => {
    const item = simulateDssItem(
      {
        abcClass: "C",
        avgDailyDemand: 10,
        leadTimeAvg: 4,
        onHand: 2,
        outgoing: 0,
        incoming: 100,
        ftu: 102,
      },
      { ...baseConfig, globalPresetCode: DSS_PRESETS.PRESET_03_LEAN },
    );
    // SS = 30, ROP = 70, S = 10*(14+4)+30 = 210, Q = 210 - 102 = 108 (không trừ lại incoming=100 thành 8)
    // FTU (102) > ROP (70) -> needsReorder = false, urgency NORMAL; DOI = 2/10 = 0.2
    assert.equal(item.availableOnHand, 2);
    assert.equal(item.daysOfInventory, 0.2);
    assert.equal(item.suggestedOrderQty, 108);
    assert.equal(item.needsReorder, false);
    assert.equal(item.urgencyLevel, "NORMAL");
  });

  it("đánh dấu deadStock khi DOI > 60 ngày ở mọi kịch bản", () => {
    const slow = simulateDssItem(
      {
        abcClass: "C",
        avgDailyDemand: 1,
        maxDailyDemand: 1,
        leadTimeAvg: 5,
        onHand: 120,
        outgoing: 0,
        incoming: 0,
        ftu: 120,
      },
      baseConfig,
    );
    assert.equal(slow.deadStock, true);
    assert.equal(slow.flashSaleRecommended, true);
    assert.equal(slow.urgencyLevel, "EXCESS_OR_PHASE_OUT");
  });
});

