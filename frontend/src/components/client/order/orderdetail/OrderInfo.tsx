import Image from "../../../Image";
import Loading from "../../../Loading";
import { LuArchive, LuCheck, LuStar, LuTruck } from "react-icons/lu";
import { RiArrowLeftSLine } from "react-icons/ri";
import { TbCancel, TbTruckReturn } from "react-icons/tb";
import { Link } from "react-router-dom";
import type { Order } from "../../../../types/type";
import useCountdown, { formatCountdown } from "../../../../hooks/useCountdown";
import { formatDateTime } from "../../../../utils/format";
import { PAYMETHOD_LABEL } from "../../../../utils/labels";

type Props = {
  order: Order;
  isLoading: boolean;
  busy?: boolean;
  onCancel?: (order: Order) => void;
  onPayAgain?: (order: Order) => void;
  onRequestReturn?: (order: Order) => void;
};

const RETURN_DAYS = 7;

const CANCELLED_BY: Record<string, string> = {
  CUSTOMER: "Bạn đã hủy đơn",
  STAFF: "Cửa hàng đã hủy đơn",
  PAYMENT: "Cổng thanh toán đã hủy đơn",
  SYSTEM: "Hệ thống tự hủy đơn",
};

const btnPrimary =
  "px-[14px] py-[7px] text-[0.9rem] font-medium text-white bg-[#C62028] hover:bg-[#a51b22] disabled:opacity-50";
const btnOutline =
  "px-[14px] py-[7px] text-[0.9rem] font-medium border border-gray-400 bg-white hover:bg-gray-50 disabled:opacity-50";

function OrderInfo({ order, isLoading, busy, onCancel, onPayAgain, onRequestReturn }: Props) {
  const steps = [
    { status: 0, label: "Chờ xác nhận", icon: <LuArchive size={24} /> },
    { status: 1, label: "Đã xác nhận", icon: <LuCheck size={24} /> },
    { status: 2, label: "Đang giao", icon: <LuTruck size={24} /> },
    { status: 3, label: "Giao thành công", icon: <LuStar size={24} /> },
  ];
  const secondsLeft = useCountdown(order?.status === -1 ? order?.paymentExpiresAt : null);

  // thời điểm đơn đi vào từng trạng thái (lấy từ lịch sử)
  const reachedAt = (status: number) =>
    order?.history?.find((h) => h.toStatus === status && h.fromStatus !== status)?.createdAt;

  const canReturn =
    order?.status === 3 &&
    !order.returnStatus &&
    !!order.deliveredAt &&
    Date.now() - new Date(order.deliveredAt).getTime() < RETURN_DAYS * 24 * 3600 * 1000;

  const banner = (tone: "red" | "amber" | "gray", icon: React.ReactNode, title: string, detail?: React.ReactNode) => (
    <div
      className={`flex flex-col items-center gap-1 py-[20px] px-[20px] border-b border-gray-300 text-center ${
        tone === "red" ? "bg-red-50" : tone === "amber" ? "bg-amber-50" : "bg-gray-50"
      }`}
    >
      <span
        className={`font-semibold flex items-center gap-2 ${
          tone === "red" ? "text-red-600" : tone === "amber" ? "text-amber-700" : "text-gray-700"
        }`}
      >
        {icon} {title}
      </span>
      {detail && <div className="text-[0.92rem] text-gray-700">{detail}</div>}
    </div>
  );

  return (
    <div className="w-full flex-1 border border-gray-300 text-black">
      {isLoading ? (
        <Loading height={70} size={50} color="black" thickness={3} />
      ) : (
        <div className=" pb-[20px]">
          <div className="flex justify-between px-[20px] py-[20px] border-b border-gray-300">
            <div className="flex flex-col gap-[8px]">
              <h4 className="uppercase">Đơn hàng</h4>

              <p className="font-medium">
                Mã: <span className="font-normal">{order?.orderCode}</span>
              </p>

              <p className="font-medium">
                Ngày: <span className="font-normal">{formatDateTime(order?.createdAt)}</span>
              </p>
            </div>

            <Link to={"/order"} className="text-center">
              <span className="flex items-center font-semibold text-gray-600">
                <RiArrowLeftSLine size={20} /> Trở về
              </span>
            </Link>
          </div>

          {order?.status === -1 ? (
            banner(
              "amber",
              <LuArchive size={22} />,
              "Chờ thanh toán MoMo",
              <div className="flex flex-col items-center gap-[10px]">
                <span>
                  {secondsLeft !== null && secondsLeft > 0 ? (
                    <>
                      Vui lòng thanh toán trong <b className="text-[#C62028]">{formatCountdown(secondsLeft)}</b>, quá hạn
                      đơn sẽ tự hủy.
                    </>
                  ) : (
                    "Đơn đã quá hạn thanh toán và sẽ được hệ thống hủy."
                  )}
                </span>
                <div className="flex gap-[10px]">
                  {secondsLeft !== null && secondsLeft > 0 && (
                    <button type="button" disabled={busy} onClick={() => onPayAgain?.(order)} className={btnPrimary}>
                      Thanh toán ngay
                    </button>
                  )}
                  <button type="button" disabled={busy} onClick={() => onCancel?.(order)} className={btnOutline}>
                    Hủy đơn
                  </button>
                </div>
              </div>,
            )
          ) : order?.status === 4 ? (
            banner(
              "red",
              <TbCancel size={25} />,
              "Đã hủy đơn hàng",
              <>
                {CANCELLED_BY[order.cancelledBy ?? ""] ?? "Đơn đã bị hủy"}
                {order.cancelReason ? `: ${order.cancelReason}` : ""}
                {reachedAt(4) ? ` (${formatDateTime(reachedAt(4))})` : ""}
              </>,
            )
          ) : order?.status === 5 ? (
            banner(
              "gray",
              <TbTruckReturn size={25} />,
              "Đã trả hàng",
              <>
                Cửa hàng đã nhận lại sách và hoàn tiền cho bạn.
                {order.returnReason ? ` Lý do: ${order.returnReason}` : ""}
              </>,
            )
          ) : order?.status === 6 ? (
            banner(
              "red",
              <LuTruck size={22} />,
              "Giao hàng không thành công",
              <>
                Đơn vị vận chuyển không giao được và đã hoàn hàng về cửa hàng.
                {order.paymethod === "momo" ? " Số tiền đã thanh toán được hoàn về ví MoMo." : ""}
              </>,
            )
          ) : (
            <>
              <div className="relative gap-y-5 grid grid-cols-2 md:grid-cols-4 py-[20px] px-[20px] border-b border-gray-300">
                {steps.map((step) => {
                  const isActive = (order?.status ?? -1) >= step.status;
                  const time = reachedAt(step.status);
                  return (
                    <div key={step.status} className="flex flex-col items-center relative z-10 bg-white">
                      <div
                        className={`w-12 h-12 rounded-full flex items-center justify-center mb-2 border-2 ${
                          isActive ? "border-green-500 text-green-500" : "border-gray-400 text-gray-400"
                        }`}
                      >
                        {step.icon}
                      </div>
                      <span className={`font-medium text-center ${isActive ? " text-green-500" : ""}`}>
                        {step.label}
                      </span>
                      {isActive && time && <span className="text-[0.8rem] text-gray-500">{formatDateTime(time)}</span>}
                    </div>
                  );
                })}
              </div>

              {order?.status === 0 && (
                <div className="flex flex-wrap items-center justify-between gap-[10px] px-[20px] py-[14px] border-b border-gray-300 bg-gray-50">
                  <span className="text-[0.92rem] text-gray-700">
                    Cửa hàng sẽ xác nhận đơn sớm. Bạn có thể hủy đơn khi cửa hàng chưa xác nhận.
                  </span>
                  <button type="button" disabled={busy} onClick={() => onCancel?.(order)} className={btnOutline}>
                    Hủy đơn hàng
                  </button>
                </div>
              )}
              {order?.status === 1 && (
                <div className="px-[20px] py-[14px] border-b border-gray-300 bg-gray-50 text-[0.92rem] text-gray-700">
                  Cửa hàng đã xác nhận và đang chuẩn bị hàng để giao cho đơn vị vận chuyển. Nếu muốn hủy, vui lòng
                  liên hệ cửa hàng.
                </div>
              )}
              {order?.status === 3 && (
                <div className="flex flex-wrap items-center justify-between gap-[10px] px-[20px] py-[14px] border-b border-gray-300 bg-gray-50">
                  <span className="text-[0.92rem] text-gray-700">
                    {order.returnStatus === "REQUESTED"
                      ? `Bạn đã gửi yêu cầu trả hàng (${order.returnReason}). Cửa hàng đang xem xét.`
                      : order.returnStatus === "REJECTED"
                        ? "Cửa hàng đã từ chối yêu cầu trả hàng của bạn."
                        : canReturn
                          ? `Sách có lỗi? Bạn có thể yêu cầu trả hàng trong ${RETURN_DAYS} ngày kể từ khi nhận hàng.`
                          : "Cảm ơn bạn đã mua hàng!"}
                  </span>
                  {canReturn && (
                    <button type="button" disabled={busy} onClick={() => onRequestReturn?.(order)} className={btnOutline}>
                      Yêu cầu trả hàng
                    </button>
                  )}
                </div>
              )}
            </>
          )}

          {order?.shipment && order.shipment.status !== "CANCELLED" && (
            <div className="px-[20px] py-[16px] border-b border-gray-300 space-y-[8px]">
              <h4 className="uppercase">Thông tin vận chuyển</h4>
              <p className="font-medium">
                {order.shipment.carrier} – Mã vận đơn: <span className="font-normal">{order.shipment.trackingCode}</span>
              </p>
              <ol className="space-y-[6px] border-l-2 border-gray-200 pl-[14px]">
                {[...order.shipment.events].reverse().map((e, i) => (
                  <li
                    key={i}
                    className={
                      i > 0 ? "text-gray-600" : e.status === "FAILED" ? "text-red-600" : "text-green-600"
                    }
                  >
                    <span className="text-[0.85rem]">{formatDateTime(e.createdAt)}</span> – {e.description}
                    {e.location ? ` (${e.location})` : ""}
                  </li>
                ))}
              </ol>
            </div>
          )}

          <div className="px-[20px]   space-y-[8px] py-[20px]">
            <h4 className="uppercase">Thông tin giao hàng</h4>

            <p className="font-medium">
              Họ tên: <span className="font-normal">{order?.fullname}</span>
            </p>

            <p className="font-medium">
              Số điện thoại: <span className="font-normal">{order?.phone}</span>
            </p>

            <p className="font-medium">
              Địa chỉ:{" "}
              <span className="font-normal">
                {[order?.speaddress, order?.ward, order?.city].filter(Boolean).join(", ")}
              </span>
            </p>

            <p className="font-medium">
              Phương thức thanh toán:{" "}
              <span className="font-normal">{PAYMETHOD_LABEL[order?.paymethod] ?? order?.paymethod}</span>
            </p>
          </div>

          <div className="w-full overflow-auto">
            <table className="w-[200%] border-collapse text-[0.9rem] sm:w-full">
              <thead>
                <tr className="text-left bg-[#F1F2F4]">
                  <th className="p-[20px]  ">Tiêu đề</th>
                  <th className="p-[20px]  ">Giá</th>
                  <th className="p-[20px]  ">Số lượng</th>
                  <th className="p-[20px]  ">Thành tiền</th>
                </tr>
              </thead>
              <tbody>
                {order?.items.map((item, index) => (
                  <tr key={index}>
                    <td className="p-[20px]  ">
                      <div className="flex items-center gap-[10px]">
                        <div className="w-[75px] h-[75px] overflow-hidden">
                          <Image
                            source={`${import.meta.env.VITE_BACKEND_URL}${item.images[0]}`}
                            alt={""}
                            className={"w-full h-full object-contain"}
                            loading="eager"
                          />
                        </div>

                        <div className="space-y-[10px] font-medium">
                          <p>{item.title}</p>
                        </div>
                      </div>
                    </td>
                    <td className="p-[20px]  ">
                      {item.discount > 0 ? (
                        <div className="flex gap-[12px]  ">
                          <del className="text-[#707072] text-[1rem]">{item.price.toLocaleString("vi-VN")}₫</del>

                          <p className="font-medium text-[#C62028]">
                            {(item.price - item.discount).toLocaleString("vi-VN")}₫
                          </p>
                        </div>
                      ) : (
                        <p className="font-medium">{item.price.toLocaleString("vi-VN")}₫</p>
                      )}
                    </td>
                    <td className="p-[20px]  ">x{item.quantity}</td>
                    <td className="p-[20px]  ">
                      {item.discount > 0
                        ? ((item.price - item.discount) * item.quantity).toLocaleString("vi-VN")
                        : (item.price * item.quantity).toLocaleString("vi-VN")}
                      ₫
                    </td>
                  </tr>
                ))}

                <tr>
                  <td className="pl-[15px] sm:pl-[20px]">
                    <hr className="border border-black" />
                  </td>
                </tr>

                {(order?.orderDiscount ?? 0) > 0 && (
                  <tr className="text-[0.95rem] text-[#C62028]">
                    <td className="px-[20px] pt-[15px]">
                      Khuyến mãi hóa đơn
                      {order?.orderPromotionName ? (
                        <>
                          {" "}
                          <b>{order.orderPromotionName}</b>
                        </>
                      ) : (
                        ""
                      )}
                      :
                    </td>
                    <td className="px-[20px] pt-[15px]">-{(order?.orderDiscount ?? 0).toLocaleString("vi-VN")}₫</td>
                  </tr>
                )}

                {order?.voucherCode && (
                  <tr className="text-[0.95rem] text-[#C62028]">
                    <td className="px-[20px] pt-[15px]">
                      Giảm voucher <b>{order.voucherCode}</b>:
                    </td>
                    <td className="px-[20px] pt-[15px]">-{(order.voucherDiscount ?? 0).toLocaleString("vi-VN")}₫</td>
                  </tr>
                )}

                <tr className="text-[1rem] font-semibold">
                  <td className="p-[20px]  ">Tổng cộng:</td>
                  <td className="p-[20px]  ">{order?.total.toLocaleString("vi-VN")}₫</td>
                </tr>
              </tbody>
            </table>
          </div>
        </div>
      )}
    </div>
  );
}

export default OrderInfo;
