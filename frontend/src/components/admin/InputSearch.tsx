import { memo, useEffect, useState } from "react";
import { useNavigate, useSearchParams } from "react-router-dom";
import { TbSearch } from "react-icons/tb";

type Props = {
  placeholder?: string;
  /** Kiểu gọn có biểu tượng kính lúp, dùng trong thanh tìm kiếm của bảng. */
  inline?: boolean;
};

function InputSearch({ placeholder = "Tìm kiếm...", inline = false }: Props) {
  const navigate = useNavigate();
  const [searchParams] = useSearchParams();
  const [search, setSearch] = useState<string>("");

  const handleSearch = (e: React.FormEvent<HTMLFormElement>) => {
    e.preventDefault();
    const params = new URLSearchParams(searchParams.toString());

    if (search.trim()) {
      params.set("q", search.trim());
    } else {
      params.delete("q");
    }
    params.set("page", "1");

    navigate(`?${params.toString()}`);
  };

  useEffect(() => {
    const q = searchParams.get("q") || "";
    setSearch(q);
  }, [searchParams]);
  if (inline) {
    return (
      <form onSubmit={handleSearch} className="relative">
        <TbSearch size={15} className="pointer-events-none absolute left-2 top-1/2 -translate-y-1/2 text-gray-400" />
        <input
          type="search"
          placeholder={placeholder}
          value={search}
          onChange={(e) => setSearch(e.target.value)}
          className="w-[280px] border border-gray-300 py-[5px] pl-7 pr-2 text-[12.5px] outline-none focus:border-gray-500"
        />
      </form>
    );
  }
  return (
    <form onSubmit={handleSearch}>
      <input
        type="search"
        placeholder={placeholder}
        value={search}
        onChange={(e) => setSearch(e.target.value)}
        className="p-[6px_10px] border border-[#b0b0b0] outline-none text-[0.8rem] placeholder:text-[0.8rem]"
      />
    </form>
  );
}

export default memo(InputSearch);
