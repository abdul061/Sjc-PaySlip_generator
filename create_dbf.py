import os
import struct


def make_field(name: str, field_type: str, length: int, decimals: int = 0) -> bytes:
    name_bytes = name.encode("ascii")[:11].ljust(11, b"\x00")
    return (
        name_bytes
        + field_type.encode("ascii")
        + b"\x00" * 4
        + struct.pack("<BB", length, decimals)
        + b"\x00" * 14
    )


def make_record(staff_id: int, name: str, position: str, salary: float, email: str, encoding: str = "gbk") -> bytes:
    return (
        b" "  # active (not deleted) record flag
        + f"{staff_id:>10d}".encode("ascii")
        + name.encode(encoding)[:30].ljust(30, b" ")
        + position.encode(encoding)[:20].ljust(20, b" ")
        + f"{salary:>12.2f}".encode("ascii")
        + email.encode("ascii")[:25].ljust(25, b" ")
    )


def main() -> None:
    fields = (
        make_field("ID", "N", 10, 0)
        + make_field("NAME", "C", 30, 0)
        + make_field("POSITION", "C", 20, 0)
        + make_field("SALARY", "N", 12, 2)
        + make_field("EMAIL", "C", 25, 0)
    )
    records = [
        make_record(1001, "John Smith", "Developer", 50000.00, "john@test.com"),
        make_record(1002, "Jane Doe", "Manager", 65000.50, "jane@test.com"),
        make_record(1003, "Bob Wilson", "Analyst", 45000.00, "bob@test.com"),
    ]

    header_size = 32 + len(fields) + 1
    record_size = 1 + 10 + 30 + 20 + 12 + 25
    header = (
        struct.pack("<BBBBIHH", 0x03, 26, 12, 9, len(records), header_size, record_size)
        + b"\x00" * 20
        + fields
        + b"\x0d"
    )
    payload = header + b"".join(records) + b"\x1a"

    output_path = "/home/abdul/Projects/DBASE/src/main/resources/dbf/STAFF.dbf"
    os.makedirs(os.path.dirname(output_path), exist_ok=True)
    with open(output_path, "wb") as f:
        f.write(payload)

    print(f"Created valid dBase III .dbf file at {output_path} ({len(payload)} bytes, {len(records)} records)")


if __name__ == "__main__":
    main()
