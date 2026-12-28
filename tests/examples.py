# Generate only fictional data. For use on a blank emulator.
from pathlib import Path
from datetime import datetime
import xlsxwriter
from openpyxl import Workbook
d=Path(__file__).resolve().parent
table=[
    ['微信支付账单明细（演示数据）'],
    ['微信昵称：虚构用户'],
    ['导出类型：全部'],
    ['交易时间','交易类型','交易对方','商品','收/支','金额(元)','支付方式','当前状态','交易单号','商户单号','备注'],
    ['2025-12-18 12:00:00','商户消费','茶百道','饮品','支出','¥14.00','零钱','支付成功','test1','fake','/'],
    ['2025-12-18 12:01:00','商户消费','茶百道','饮品','支出','¥14.00','零钱','支付成功','test2','fake','/'],
    ['2025-12-19 18:00:00','商户消费','示例食堂','餐食','支出','¥23.50','零钱','已退款(¥5.00)','test3','fake','/'],
    ['2025-12-20 11:41:00','商户消费-退款','示例食堂','餐食','收入','¥5.00','零钱','退款成功','test4','fake','/'],
    ['2025-12-20 12:41:00','转账','家人','转账','收入','¥1,200.00','零钱','已收款','test5','fake','/'],
    ['2025-12-20 15:41:00','零钱提现','银行','/','/','¥120.00','零钱','提现成功','test6','fake','/'],
    ['2025-12-20 15:42:00','商户消费','某商户','/','支出','¥80.00','零钱','支付失败','test7','fake','/'],
    [datetime(2025,12,21,14,8,32),'商户消费','地铁','/','支出',3.20,'零钱','支付成功','test8','fake','/']
]
wb=xlsxwriter.Workbook(str(d/'shared.xlsx'))
sheet=wb.add_worksheet()
for i,row in enumerate(table):
    sheet.write_row(i,0,row)
wb.close()
wb=Workbook()
for row in table:
    wb.active.append(row)
wb.save(d/'inline.xlsx')
