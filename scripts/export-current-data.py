"""Read-only export of current MySQL rows as one explicit-column INSERT per row."""
from pathlib import Path
import datetime as dt
import json
import os
import re
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
CLIENT = Path('D:/mysql-5.7.44-winx64/bin')


def main():
    config = {}
    for line in (ROOT / 'config/application-local.properties').read_text(encoding='utf-8-sig').splitlines():
        if '=' in line and not line.lstrip().startswith(('#', '!')):
            key, value = line.split('=', 1)
            config[key.strip()] = value.strip()
    database = os.environ.get('DB_NAME', 'agri_help')
    host = os.environ.get('DB_HOST', 'localhost')
    port = os.environ.get('DB_PORT', '3306')
    url = config.get('spring.datasource.url', '')
    if url:
        match = re.match(r'jdbc:mysql://([^:/]+)(?::(\d+))?/([^?]+)', url)
        if not match:
            raise ValueError('Unsupported local JDBC URL')
        host, port, database = match[1], match[2] or '3306', match[3]
    if not re.fullmatch(r'[A-Za-z0-9_]+', database):
        raise ValueError('Invalid database name')
    user = os.environ.get('DB_USER', config.get('spring.datasource.username', 'root'))
    password = os.environ.get('DB_PASSWORD', config.get('spring.datasource.password', ''))
    def option(value):
        return '"' + value.replace('\\', '\\\\').replace('"', '\\"') + '"'
    with tempfile.NamedTemporaryFile(mode='w', encoding='utf-8', suffix='.cnf', delete=False) as file:
        options = Path(file.name)
        file.write('[client]\nhost=' + option(host) + '\nport=' + port + '\nuser=' + option(user)
                   + '\npassword=' + option(password) + '\ndefault-character-set=utf8mb4\n')
    try:
        def query(sql):
            result = subprocess.run([str(CLIENT / 'mysql.exe'), '--defaults-extra-file=' + str(options),
                                     '--connect-timeout=8', '--batch', '--skip-column-names', database], input=sql.encode('utf-8'),
                                    stdout=subprocess.PIPE, stderr=subprocess.PIPE, check=True)
            return result.stdout.decode('utf-8').strip()
        tables = query("SELECT TABLE_NAME FROM information_schema.TABLES WHERE TABLE_SCHEMA=DATABASE() "
                       "AND TABLE_TYPE='BASE TABLE' ORDER BY TABLE_NAME").splitlines()
        dependencies = {table: set() for table in tables}
        rows = query("SELECT TABLE_NAME,REFERENCED_TABLE_NAME FROM information_schema.KEY_COLUMN_USAGE "
                     "WHERE TABLE_SCHEMA=DATABASE() AND REFERENCED_TABLE_NAME IS NOT NULL")
        for row in rows.splitlines():
            table, parent = row.split('\t')
            if parent != table:
                dependencies[table].add(parent)
        ordered = []
        while len(ordered) < len(tables):
            ready = sorted(table for table in tables if table not in ordered and dependencies[table] <= set(ordered))
            if not ready:
                raise RuntimeError('Cyclic foreign keys require a dedicated import order')
            ordered.extend(ready)
        stamp = dt.datetime.now().strftime('%Y%m%d-%H%M%S')
        destination = ROOT / 'data/database-export' / stamp
        destination.mkdir(parents=True)
        base = [str(CLIENT / 'mysqldump.exe'), '--defaults-extra-file=' + str(options),
                '--default-character-set=utf8mb4', '--set-gtid-purged=OFF', '--skip-comments', '--skip-triggers']
        dump = subprocess.run(base + ['--single-transaction', '--quick', '--no-create-info', '--complete-insert',
                                     '--skip-extended-insert', '--skip-add-locks', '--skip-disable-keys',
                                     '--hex-blob', '--order-by-primary', database] + ordered,
                              stdout=subprocess.PIPE, stderr=subprocess.PIPE, check=True).stdout.decode('utf-8')
        inserts = {table: [] for table in ordered}
        for line in dump.splitlines():
            if line.startswith('INSERT INTO '):
                match = re.match(r'INSERT INTO `([^`]+)` ', line)
                if not match or match[1] not in inserts or not line.endswith(';'):
                    raise RuntimeError('Unexpected INSERT format')
                inserts[match[1]].append(line)
        counts = {table: len(inserts[table]) for table in ordered}
        content = ['-- Current data snapshot: ' + stamp, '-- Import once into empty tables; no rows are deleted.',
                   'SET NAMES utf8mb4;', "SET @export_previous_time_zone=@@SESSION.time_zone;",
                   "SET time_zone='+00:00';", 'SET @export_previous_sql_mode=@@SESSION.sql_mode;',
                   "SET sql_mode='NO_AUTO_VALUE_ON_ZERO';", 'USE `' + database + '`;', 'START TRANSACTION;']
        for table in ordered:
            content.extend(['', '-- ' + table + ': ' + str(counts[table]) + ' rows'] + inserts[table])
        content.extend(['', 'COMMIT;', 'SET time_zone=@export_previous_time_zone;',
                        'SET sql_mode=@export_previous_sql_mode;', ''])
        (destination / '02-data-inserts.sql').write_text('\n'.join(content), encoding='utf-8')
        schema = subprocess.run(base + ['--no-data', '--skip-add-drop-table', database] + ordered,
                                stdout=subprocess.PIPE, stderr=subprocess.PIPE, check=True).stdout
        (destination / '01-current-schema.sql').write_bytes(('USE `' + database + '`;\n').encode() + schema)
        (destination / '00-create-database.sql').write_text(
            'CREATE DATABASE IF NOT EXISTS `' + database + '` CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;\n',
            encoding='utf-8')
        (destination / 'row-counts.json').write_text(json.dumps(counts, ensure_ascii=False, indent=2), encoding='utf-8')
        total = sum(counts.values())
        notes = f'''# 当前数据库插入语句

导出时间：{stamp}。数据库：`{database}`。共{len(tables)}张表、{total}条记录。

- `02-data-inserts.sql`：所需的数据插入语句，每条记录单独一条 INSERT，显式列出字段，按外键依赖排序。
- `01-current-schema.sql`：本机实际表结构，包含运行中新增的字段与扩展业务表。
- `00-create-database.sql`：新环境建库。
- `row-counts.json`：各表记录数，空表保留说明，不编造数据。

使用 MySQL 5.7+ 的数据库工具按00、01、02顺序运行；已有相同结构的空表只运行02。不要先执行项目旧版02-seed.sql，以免主键和账号冲突。脚本保留原ID、密码哈希、时间、审核状态和库存，不删除或覆盖已有记录；非空表重复导入会正常报重复键错误。

导出过程只读，未在当前数据库执行插入。TIMESTAMP以UTC导出并在脚本中设置UTC会话，导入后恢复原时区。产品图片是路径引用，迁移时还需要复制项目根目录的uploads文件夹。账号密码保留数据库中的哈希，不能由SQL还原明文。

本目录属于被Git忽略的本地data目录，没有随代码推送到GitHub。
'''
        (destination / '导入说明.md').write_text(notes, encoding='utf-8')
        print(json.dumps({'directory': str(destination), 'tables': counts, 'total_rows': total}, ensure_ascii=False))
    finally:
        options.unlink(missing_ok=True)


if __name__ == '__main__':
    main()
