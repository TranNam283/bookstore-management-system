import axios from "axios";
import { useState } from "react";
import toast from "react-hot-toast";
import Swal from "sweetalert2";
import { adminAuthHeader } from "../../utils/adminAuth";
import { askReason } from "../../utils/askReason";
import type { Order } from "../../types/type";

const API = import.meta.env.VITE_BACKEND_URL;

const STAFF_CANCEL_REASONS = [
  "Sách đã hết hàng / không đủ số lượng",
  "Không liên lạc được với khách hàng",
  "Khách gọi điện yêu cầu hủy đơn",
  "Thông tin giao hàng không hợp lệ",
];

const REJECT_RETURN_REASONS = [
  "Sách đã qua sử dụng / không còn nguyên vẹn",
  "Không đúng sách của đơn hàng",
  "Lý do trả hàng không thuộc chính sách đổi trả",
];

const confirm = async (title: string, text: string, confirmText: string) =>
  (
    await Swal.fire({
      title,
      text,
      icon: "question",
      showCancelButton: true,
      confirmButtonText: confirmText,
      cancelButtonText: "Thôi",
    })
  ).isConfirmed;

/**
 * Các bước cửa hàng tự làm trên hóa đơn: xác nhận, tạo vận đơn (bàn giao ĐVVC), hủy, duyệt / từ
 * chối trả hàng. "Đang giao" / "Giao thành công" do đơn vị vận chuyển báo về, không có nút ở đây.
 */
export default function useOrderActions(onDone: () => unknown) {
  const [isLoading, setIsLoading] = useState(false);

  const run = async (call: () => Promise<{ data: Order }>, success: (o: Order) => string) => {
    setIsLoading(true);
    const loading = toast.loading("Đang xử lý...");
    try {
      const res = await call();
      toast.success(success(res.data));
      await onDone();
      return res.data;
    } catch (err: any) {
      toast.error(err?.response?.data?.message || "Thao tác thất bại");
      return null;
    } finally {
      toast.dismiss(loading);
      setIsLoading(false);
    }
  };

  const confirmOrder = async (order: Order) => {
    if (!(await confirm(`Xác nhận đơn #${order.orderCode}?`, "Cửa hàng nhận đơn và chuẩn bị hàng để giao.", "Xác nhận đơn")))
      return null;
    return run(
      () => axios.put(`${API}/api/order/${order.id}`, null, { params: { status: 1 }, headers: adminAuthHeader() }),
      () => "Đã xác nhận đơn hàng",
    );
  };

  const createShipment = async (order: Order) => {
    if (
      !(await confirm(
        `Bàn giao đơn #${order.orderCode} cho đơn vị vận chuyển?`,
        "Hệ thống tạo vận đơn và nhận mã vận đơn. Khi shipper đến lấy hàng, đơn tự chuyển sang “Đang giao”.",
        "Tạo vận đơn",
      ))
    )
      return null;
    return run(
      () => axios.post(`${API}/api/shipping/orders/${order.id}`, null, { headers: adminAuthHeader() }),
      (o) => `Đã tạo vận đơn ${o.shipment?.trackingCode ?? ""}`,
    );
  };

  const cancelOrder = async (order: Order) => {
    const reason = await askReason({
      title: `Hủy đơn #${order.orderCode}?`,
      text: "Hàng được hoàn về kho; đơn đã thanh toán MoMo sẽ được hoàn tiền tự động.",
      reasons: STAFF_CANCEL_REASONS,
      confirmText: "Hủy đơn",
      danger: true,
    });
    if (!reason) return null;
    return run(
      () =>
        axios.put(`${API}/api/order/${order.id}`, null, {
          params: { status: 4, reason },
          headers: adminAuthHeader(),
        }),
      () => "Đã hủy đơn hàng",
    );
  };

  const approveReturn = async (order: Order) => {
    if (
      !(await confirm(
        `Duyệt trả hàng đơn #${order.orderCode}?`,
        "Xác nhận đã nhận lại hàng: sách được cộng lại vào kho và hoàn tiền cho khách.",
        "Duyệt trả hàng",
      ))
    )
      return null;
    return run(
      () => axios.post(`${API}/api/order/${order.id}/return/approve`, null, { headers: adminAuthHeader() }),
      () => "Đã duyệt trả hàng",
    );
  };

  const rejectReturn = async (order: Order) => {
    const reason = await askReason({
      title: `Từ chối trả hàng đơn #${order.orderCode}?`,
      reasons: REJECT_RETURN_REASONS,
      confirmText: "Từ chối",
      danger: true,
    });
    if (!reason) return null;
    return run(
      () => axios.post(`${API}/api/order/${order.id}/return/reject`, { reason }, { headers: adminAuthHeader() }),
      () => "Đã từ chối yêu cầu trả hàng",
    );
  };

  return { confirmOrder, createShipment, cancelOrder, approveReturn, rejectReturn, isLoading };
}
