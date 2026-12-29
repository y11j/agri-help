# 农产品滞销登记与助农对接平台（乡遇）

依据《谭月怡开题报告》实现。用户确认采用 MyBatis XML、平台简称采用“乡遇”、图片必填、供应时间为起止日期。

## 工程结构

```text
frontend/                        独立 Vue3 + Vite 工程
  src/components/                导航、表单、产品卡片、分页
  src/api.js                     HTTP 请求封装
  public/demo/                   演示插画
  dist/                          前端独立构建产物
backend/                         独立 Spring Boot3 + JDK17 工程
  src/main/java/cn/agri/
    controller/                  REST 接口
    service/                     业务规则、权限、事务、日志
    mapper/                      六个 MyBatis Mapper 接口
    common/                      校验和业务异常
    web/                         会话认证与统一异常处理
  src/main/resources/mapper/     六个 Mapper XML，保存业务 SQL
  src/test/                      真实 MySQL 事务回滚集成测试
sql/                             数据库脚本
config/                          本地连接配置，密码文件被 Git 忽略
docs/                            需求、接口、设计、部署、验收和截图
开发过程.md                       开发步骤、失败原因与修复记录
archive/                         旧原型备份，不参与新版构建
```

前端独立运行在5173端口，后端8080端口只提供 API 和上传资源。后端 JAR 不包含 Vue 页面。正式数据库是用户指定的 `localhost:3306/agri_help`，已在本机 MySQL5.7.44 验证，不使用 H2。

## 运行

前后端启动后，访问 **http://127.0.0.1:5173**。

| 身份 | 用户名 | 演示密码 |
| --- | --- | --- |
| 管理员 | admin | Demo123456 |
| 农户 | guangdong1farmer | 12345678 |
| 采购方 / 爱心助农用户 | guangdong1buyer | 12345678 |

IDEA 打开项目根目录，设置 JDK17，运行 `backend/src/main/java/cn/agri/Application.java`，运行配置中的工作目录设为项目根目录。

也可在项目根目录的 PowerShell 终端启动后端：

```powershell
$env:JAVA_HOME="$env:USERPROFILE\.jdks\semeru-17.0.9"
$env:PATH="$env:JAVA_HOME\bin;$env:PATH"
mvn -s settings.xml -f backend/pom.xml spring-boot:run
```

VS Code 打开项目根目录，在另一个终端启动前端：

```powershell
cd frontend
npm install
npm run dev
```

MySQL 服务需要开启。本地密码保存在 `config/application-local.properties`，不随源码分发；启动脚本已删除。终端启动的服务按 Ctrl+C 停止。

完整账号和商品清单见 `docs/演示数据/`。当前演示数据覆盖大陆31个省级行政区（不含港澳台），各1个农户与1个采购方，每个农户2件商品。商品和图片通过农户接口提交，初始为待审核，需管理员审核后公开。山西使用 `shanxi`，陕西使用 `shaanxi`。

## 界面设计

首页和工作台已恢复原绿色主题、小圆角与直角下划线页签；供需大厅单独试用瀑布流商品卡片、横向胶囊筛选与滚动加载。私聊支持联系人搜索、商品链接、字数提示和Ctrl/Cmd+Enter发送。设计规则见 `DESIGN.md`，改版验证见 `docs/全站界面与私聊改版记录.md`。

## 供需对接扩展

滞销登记支持三组表单、临期提醒、状态页签和发布后管理；采购需求支持收货地区、卡片详情展开、修改重审和主动关闭。说明见 [供需发布与管理优化](docs/供需发布与管理优化.md)。

交易订单卡片支持“查看进度”，弹窗展示实际操作人和时间，并提供当前用户可执行的操作。历史订单缺失时间明确标注。说明与验证见 [订单进度时间线](docs/订单进度时间线.md)。

已补充 WebSocket 实时私聊（心跳、自动重连、离线补拉）、数据库收藏、基于购买与收藏行为的用户协同过滤，以及热门、当季、预售与标签冷启动推荐。采购方在注册和个人资料中从分组标签多选，最多12个；农户种植标签仍可填写。使用方法、算法、接口和验证见 [实时聊天与智能推荐](docs/实时聊天与智能推荐.md)。

- 采购方在注册或个人资料中选择采购标签，农户可填写种植标签。采购方看到匹配商品优先排序，相关商品审核通过时会收到站内通知。农户可填写省市和种植作物，首页按城市汇总。
- 买卖双方可从商品详情或采购需求进入私聊，发送文字和可点击的商品链接。采购需求经管理员审核后公开，农户联系采购方后，由采购方对具体商品发起申请。
- 对接状态依次为待确认、待付款、待发货、待收货、已完成。付款和发货由双方手动标记。历史已接受的申请从待付款继续。
- 农户登记时可以参考同品名、同单位的有效报价均价。商品卡片上的农户账号可进入农户主页查看动态。

后端启动时会通过 `marketplace-schema.sql` 创建新增表，数据库账号需要相应的建表权限。地图边界和城市中心点随前端提供，基础数据来自 [DataV.GeoAtlas](https://datav.aliyun.com/portal/school/atlas/area_selector) 和 [China-GeoData](https://github.com/Supeset/China-GeoData)。

首页地形图像来自 [NASA Goddard Space Flight Center Scientific Visualization Studio 的 Blue Marble](https://svs.gsfc.nasa.gov/2915/)。

## 数据库脚本

新库依次执行：`sql/00-database.sql`（建库）、`sql/01-schema.sql`（六张表、外键、索引）、`sql/02-seed.sql`（演示账号、分类、产品、审核和公告）。初始化数据仅执行一次。

`sql/03-supply-period.sql` 是给开发早期已建库补充起始日期的历史迁移，本机已执行。新安装使用01脚本后不要再运行03。

本机也可执行 `python scripts/mysql-project.py --initialize`。工具遇到非空库会停止，不清空已有数据，密码经临时文件传递并自动删除。

## 验证与构建

根目录执行 `./验证.ps1`，或在 JDK17 环境分别执行：

```powershell
mvn -s settings.xml -f backend/pom.xml package
cd frontend
npm ci
npm run build
```

后端产物：`backend/target/agri-help-backend-1.0.0.jar`；前端产物：`frontend/dist/`。23项后端测试（含真实 MySQL 与 WebSocket 集成验证）与3项前端日期测试通过，前后端构建和浏览器核心流程验收通过，详见验收记录。

## 功能与文档

AI辅助审核支持任务统计、审核建议和置信度、内容与历史查看、单条重新分析和人工确认。高置信度且条件齐全时自动通过，建议驳回及不确定内容交管理员处理。配置、状态流转和实现说明见 [AI辅助审核实现逻辑](docs/AI辅助审核实现逻辑.md)。

实现三角色注册登录、资料维护和用户管理；滞销登记、必填图片、供应起止日期、修改重审和撤回；审核意见与历史；公开条件检索和分页；对接申请、接受拒绝、完成取消；公告草稿与发布及编辑删除；后台统计。

- `开发过程.md`：旧版偏差和新版每一步实施记录。
- `项目文件说明.md`：各目录、源码、配置、数据库脚本及生成文件的用途。
- `docs/开题报告需求对照.md`：需求与验收清单。
- `docs/接口与设计.md`：接口、数据关系与状态规则。
- `docs/部署与用户手册.md`：安装、部署和三角色操作。
- `docs/验收记录.md`、`docs/screenshots/`：测试证据与功能截图。
- `docs/中期汇报演示流程与讲解稿.md`：8–10分钟演示流程、逐步口述稿和常见提问。

业务范围按报告为信息撮合，无支付、物流、资金结算。提交申请时校验可售库存；农户接受订单后预留数量，取消后释放，采购方确认收货完成订单时自动扣减库存。农户可另行登记平台外售出数量，不能占用已接受订单的预留库存。库存归零后标记已售出并自动下架。历史已完成订单不追溯扣减，以免重复影响原有库存。演示图片是插画，验收记录明确标记为演示。演示账号用于本地验收；实际部署需更换正式凭据及数据库账号。
