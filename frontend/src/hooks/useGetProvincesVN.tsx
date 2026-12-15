import axios from "axios";
import useSWR from "swr";
import type { Province } from "../types/type";

type ResponseType = {
  data: Province[];
};

const fetcher = (url: string) => axios.get(url).then((res) => res.data);

// Lấy tỉnh/thành + phường/xã từ backend của mình (dữ liệu lưu sẵn trong project),
// không gọi API bên ngoài nữa để trang thanh toán luôn chọn được địa chỉ.
export default function useGetProvinces() {
  const url = `${import.meta.env.VITE_BACKEND_URL}/api/province`;
  const { data, error, isLoading, mutate } = useSWR<ResponseType>(url, fetcher, {
    revalidateOnFocus: false,
    revalidateIfStale: false,
    errorRetryCount: 3,
  });

  return {
    provinces: data?.data,
    error,
    isLoading,
    mutate,
  };
}
