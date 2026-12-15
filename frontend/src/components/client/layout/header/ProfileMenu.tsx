import { memo } from "react";
import { Link } from "react-router-dom";
import {
  LuLogIn,
  LuLogOut,
  LuMapPin,
  LuPackage,
  LuUserPlus,
  LuUserRound,
} from "react-icons/lu";
import useLogout from "../../../../hooks/useLogout";
import type { User } from "../../../../types/type";

type Props = {
  profileMenuOpen: boolean;
  user?: User;
  onClose: () => void;
};

function ProfileMenu({ profileMenuOpen, user, onClose }: Props) {
  const { handleLogout, isLoading } = useLogout();

  if (!profileMenuOpen) return null;
  return (
    <div
      className="absolute right-0 top-[calc(100%+10px)] z-[60] w-[280px] max-w-[calc(100vw-2rem)] overflow-hidden rounded-xl border border-gray-200 bg-white text-sm shadow-[0_16px_40px_rgba(15,23,42,0.16)]"
    >
      {user ? (
        <>
          <div className="flex items-center gap-3 border-b border-gray-100 bg-gray-50 px-4 py-4">
            <div className="flex h-11 w-11 shrink-0 items-center justify-center rounded-full bg-[#C62028]/10 text-[#C62028]">
              <LuUserRound size={22} />
            </div>
            <div className="min-w-0">
              <p className="truncate font-semibold text-gray-900">
                Xin chào, {user.fullname}
              </p>
              <p className="truncate text-xs text-gray-500">{user.email}</p>
            </div>
          </div>

          <div className="p-2">
            <Link
              to="/account"
              onClick={onClose}
              className="flex items-center gap-3 rounded-lg px-3 py-2.5 text-gray-700 transition hover:bg-gray-50 hover:text-[#C62028]"
            >
              <LuUserRound size={18} />
              <span>Thông tin tài khoản</span>
            </Link>
            <Link
              to="/order"
              onClick={onClose}
              className="flex items-center gap-3 rounded-lg px-3 py-2.5 text-gray-700 transition hover:bg-gray-50 hover:text-[#C62028]"
            >
              <LuPackage size={18} />
              <span>Đơn hàng của tôi</span>
            </Link>
            <Link
              to="/address"
              data-testid="address"
              onClick={onClose}
              className="flex items-center gap-3 rounded-lg px-3 py-2.5 text-gray-700 transition hover:bg-gray-50 hover:text-[#C62028]"
            >
              <LuMapPin size={18} />
              <span>Sổ địa chỉ</span>
            </Link>
          </div>

          <div className="border-t border-gray-100 p-2">
            <button
              type="button"
              disabled={isLoading}
              onClick={() => void handleLogout("client")}
              className="flex w-full items-center gap-3 rounded-lg px-3 py-2.5 text-left text-red-600 transition hover:bg-red-50 disabled:cursor-wait disabled:opacity-60"
            >
              <LuLogOut size={18} />
              <span>{isLoading ? "Đang đăng xuất..." : "Đăng xuất"}</span>
            </button>
          </div>
        </>
      ) : (
        <>
          <div className="border-b border-gray-100 bg-gray-50 px-4 py-4">
            <p className="font-semibold text-gray-900">Tài khoản của bạn</p>
            <p className="mt-1 text-xs text-gray-500">
              Đăng nhập để xem đơn hàng và thông tin cá nhân.
            </p>
          </div>
          <div className="space-y-2 p-3">
            <Link
              to="/login"
              onClick={onClose}
              className="flex items-center justify-center gap-2 rounded-lg bg-[#C62028] px-4 py-2.5 font-semibold text-white transition hover:bg-[#a81b22]"
            >
              <LuLogIn size={17} />
              Đăng nhập
            </Link>
            <Link
              to="/register"
              onClick={onClose}
              className="flex items-center justify-center gap-2 rounded-lg border border-gray-200 px-4 py-2.5 font-medium text-gray-700 transition hover:border-gray-300 hover:bg-gray-50"
            >
              <LuUserPlus size={17} />
              Tạo tài khoản mới
            </Link>
          </div>
        </>
      )}
    </div>
  );
}

export default memo(ProfileMenu);
