import assert from "node:assert/strict";
import { test } from "node:test";
import {
  cleanGroups, describeGroup, formToGroups, groupsToForm, parseSearchGroups, rangeError,
} from "../src/utils/advancedSearch.ts";

const fields = [
  { key: "state", label: "Trạng thái", type: "select", options: [
    { value: "RUNNING", label: "Đang chạy" }, { value: "UPCOMING", label: "Sắp diễn ra" },
  ] },
  { key: "name", label: "Tên", type: "text" },
  { key: "amount", label: "Số tiền", type: "number", unit: "đ" },
  { key: "date", label: "Ngày", type: "date" },
];

test("ô lọc -> nhóm điều kiện: chọn nhiều là OR, khoảng là >= AND <=, chữ là contains", () => {
  const groups = formToGroups({
    state: { values: ["RUNNING", "UPCOMING"], text: "", from: "", to: "" },
    name: { values: [], text: "  tết ", from: "", to: "" },
    amount: { values: [], text: "", from: "1000", to: "5000" },
    date: { values: [], text: "", from: "", to: "2026-12-31" },
  }, fields);
  assert.deepEqual(groups, [
    { logic: "OR", conditions: [
      { field: "state", operator: "=", value: "RUNNING" },
      { field: "state", operator: "=", value: "UPCOMING" },
    ] },
    { logic: "AND", conditions: [{ field: "name", operator: "contains", value: "tết" }] },
    { logic: "AND", conditions: [
      { field: "amount", operator: ">=", value: "1000" },
      { field: "amount", operator: "<=", value: "5000" },
    ] },
    { logic: "AND", conditions: [{ field: "date", operator: "<=", value: "2026-12-31" }] },
  ]);
});

test("ô để trống thì không tạo điều kiện", () => {
  assert.deepEqual(formToGroups({ state: { values: [], text: "", from: "", to: "" } }, fields), []);
});

test("đọc lại bộ lọc từ URL vào các ô", () => {
  const groups = formToGroups({
    state: { values: ["RUNNING"], text: "", from: "", to: "" },
    amount: { values: [], text: "", from: "", to: "5000" },
  }, fields);
  const form = groupsToForm(groups, fields);
  assert.deepEqual(form.state.values, ["RUNNING"]);
  assert.equal(form.amount.to, "5000");
  assert.equal(form.amount.from, "");
});

test("nhãn bộ lọc dễ đọc", () => {
  const [state, amount, date] = formToGroups({
    state: { values: ["RUNNING", "UPCOMING"], text: "", from: "", to: "" },
    amount: { values: [], text: "", from: "1000", to: "5000" },
    date: { values: [], text: "", from: "2026-12-01", to: "" },
  }, fields);
  assert.equal(describeGroup(state, fields), "Trạng thái: Đang chạy, Sắp diễn ra");
  assert.equal(describeGroup(amount, fields), "Số tiền: 1.000đ – 5.000đ");
  assert.equal(describeGroup(date, fields), "Ngày: từ 01/12/2026");
});

test("báo lỗi khi từ > đến", () => {
  assert.notEqual(rangeError({ values: [], text: "", from: "9", to: "1" }, fields[2]), "");
  assert.equal(rangeError({ values: [], text: "", from: "1", to: "9" }, fields[2]), "");
  assert.notEqual(rangeError({ values: [], text: "", from: "2026-12-31", to: "2026-12-01" }, fields[3]), "");
});

test("URL hỏng hoặc sai cấu trúc thì bỏ qua", () => {
  assert.deepEqual(parseSearchGroups("{not json"), []);
  assert.deepEqual(parseSearchGroups(JSON.stringify([{ logic: "XOR", conditions: [] }])), []);
  assert.deepEqual(cleanGroups([{ logic: "AND", conditions: [{ field: "name", operator: "=", value: "  " }] }]), []);
});
