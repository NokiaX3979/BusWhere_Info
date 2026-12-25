# -*- coding: utf-8 -*-
# 复制一份中文文件名的 APK（源码只用 ASCII 转义，避免 Windows 控制台/管道编码问题）
import os
import shutil
import sys

dist, ver = sys.argv[1], sys.argv[2]
cn = "\u8f66\u8f86\u4fe1\u606f"  # 车辆信息
src = os.path.join(dist, "businfo-%s.apk" % ver)
dst = os.path.join(dist, "%s-%s.apk" % (cn, ver))
shutil.copyfile(src, dst)
print("OK ->", dst)
