# Metadata Activity Capabilities

## 格式

JSON 顶层以 package 为键，第二层以 `metadata_activity` 为键。每个 Activity 对象只包含 `bridges`、`callbacks`、`settings` 三个字符串数组；数组内容已去重并按字典序稳定排序。

## 汇总

能力数量为各 Activity 数组内去重后的条目总数。

| 项目 | 数量 |
| --- | ---: |
| App | 10 |
| Activity | 10 |
| bridges 去重能力 | 51 |
| callbacks 去重能力 | 11 |
| settings 去重能力 | 8 |

## 生成来源

- `docs/validation/metadata-api-index/activity-audit-part1.jsonl`
- `docs/validation/metadata-api-index/activity-audit-part2.jsonl`
- `docs/validation/metadata-api-index/activity-audit-part3.jsonl`

仅汇总其中 `classification` 为 `bridge`、`callback` 或 `setting` 的 84 条记录。
