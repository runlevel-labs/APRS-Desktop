"""Rebuild the local place index from the official GeoNames dumps in the supplied directory."""
import gzip
import re
import sys
from pathlib import Path
from zipfile import ZipFile


def rows(directory, archive):
    with ZipFile(directory / f"{archive}.zip") as source:
        with source.open(f"{archive}.txt") as data:
            for line in data:
                yield line.decode("utf-8").rstrip("\r\n").split("\t")


def main(source, output):
    records = set()
    regions = {}
    admin = source / "admin1CodesASCII.txt"
    if admin.is_file():
        for line in admin.read_text(encoding="utf-8").splitlines():
            fields = line.split("\t")
            regions[fields[0]] = fields[1]

    def add(name, alias, country, region, postal, lat, lon, population):
        if not name or not re.fullmatch(r"[A-Z]{2}", country) or not lat or not lon:
            return
        if not (-90 <= float(lat) <= 90 and -180 <= float(lon) <= 180):
            return
        records.add((name, alias, country, region, postal, lat, lon, population))

    for fields in rows(source, "cities15000"):
        if len(fields) >= 15:
            name, ascii_name = fields[1:3]
            lat, lon = fields[4:6]
            country, admin1, population = fields[8], fields[10], fields[14]
            add(name, ascii_name, country, regions.get(f"{country}.{admin1}", ""), "", lat, lon, population or "0")

    for archive in ("DE", "AT", "CH"):
        for fields in rows(source, archive):
            if len(fields) >= 11:
                country, postal, name, region = fields[:4]
                add(name, name, country, region, postal, fields[9], fields[10], "0")

    output.parent.mkdir(parents=True, exist_ok=True)
    data = "\n".join("\t".join(row) for row in sorted(records)) + "\n"
    output.write_bytes(gzip.compress(data.encode("utf-8"), mtime=0))
    print(f"{len(records)} place and postal records -> {output} ({output.stat().st_size} bytes)")


if __name__ == "__main__":
    main(Path(sys.argv[1]), Path(sys.argv[2]))
