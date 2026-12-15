import { Link, useNavigate } from "react-router-dom";
import Image from "../../../Image";
import MenuDropDown from "./MenuDropDown";
import SearchDesktop from "./SearchDesktop";
import ProfileMenu from "./ProfileMenu";
import { CiShoppingCart } from "react-icons/ci";
import { CiUser, CiSearch } from "react-icons/ci";
import { AiOutlineMenu } from "react-icons/ai";
import SearchMobile from "./SearchMobile";
import MenuMobile from "./MenuMobile";
import Overplay from "../../Overplay";
import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import useGetCategories from "../../../../hooks/client/useGetCategories";
import useGetCurrentUser from "../../../../hooks/useGetCurrentUser";
import useGetCart from "../../../../hooks/client/useGetCart";
function Header() {
  const navigate = useNavigate();
  const { user } = useGetCurrentUser("client");
  const { cart } = useGetCart(user?.id || "");
  const { categories } = useGetCategories();

  const [searchOpen, setSearchOpen] = useState<boolean>(false);
  const [menuMobileOpen, setMenuMobileOpen] = useState<boolean>(false);
  const [profileMenuOpen, setProfileMenuOpen] = useState<boolean>(false);
  const desktopProfileRef = useRef<HTMLDivElement>(null);
  const mobileProfileRef = useRef<HTMLDivElement>(null);

  const openProfileMenu = useCallback(() => {
    setProfileMenuOpen(true);
    setMenuMobileOpen(false);
    setSearchOpen(false);
  }, []);

  const closeProfileMenu = useCallback(() => {
    setProfileMenuOpen(false);
  }, []);

  const toggleProfileMenu = useCallback(() => {
    if (!user) {
      navigate("/login");
      return;
    }
    if (profileMenuOpen) {
      closeProfileMenu();
    } else {
      openProfileMenu();
    }
  }, [
    closeProfileMenu,
    navigate,
    openProfileMenu,
    profileMenuOpen,
    user,
  ]);

  const totalQuantity = useMemo(() => {
    return (
      cart?.items.reduce((sum, item) => {
        return sum + (item?.quantity || 0);
      }, 0) || 0
    );
  }, [cart?.items]);

  const toggleSearch = useCallback(() => {
    setSearchOpen((prev) => !prev);
    setMenuMobileOpen(false);
    setProfileMenuOpen(false);
  }, []);

  const toggleMobileMenu = useCallback(() => {
    setMenuMobileOpen((prev) => !prev);
    setSearchOpen(false);
    setProfileMenuOpen(false);
  }, []);

  useEffect(() => {
    const closeProfileMenu = (event: MouseEvent) => {
      const target = event.target as Node;
      if (
        !desktopProfileRef.current?.contains(target) &&
        !mobileProfileRef.current?.contains(target)
      ) {
        setProfileMenuOpen(false);
      }
    };
    const closeOnEscape = (event: KeyboardEvent) => {
      if (event.key === "Escape") setProfileMenuOpen(false);
    };
    const handleResize = () => {
      if (window.innerWidth >= 1024) {
        setMenuMobileOpen(false);
        setSearchOpen(false);
      }
    };

    document.addEventListener("mousedown", closeProfileMenu);
    document.addEventListener("keydown", closeOnEscape);
    window.addEventListener("resize", handleResize);
    return () => {
      document.removeEventListener("mousedown", closeProfileMenu);
      document.removeEventListener("keydown", closeOnEscape);
      window.removeEventListener("resize", handleResize);
    };
  }, []);
  return (
    <>
      <header className="w-full bg-white sticky top-0 border-b border-gray-200 z-[15] text-black">
        <div className=" py-[20px] px-[15px] relative">
          <div className="w-full max-w-[1200px] mx-auto flex justify-between items-center">
            <Link to={"/"}>
              <Image
                source={"/assets/logo.png"}
                alt={"logo"}
                className={"w-[100px]"}
                loading="eager"
              />
            </Link>

            <nav className="hidden lg:block">
              <ul className="flex items-center gap-[30px] text-[0.9rem] font-semibold uppercase">
                <li className="relative group">
                  <span className="cursor-pointer relative after:content-[''] after:absolute after:-bottom-2.5 after:left-0 after:w-full after:h-[1.5px] after:bg-black after:origin-left after:scale-x-0 after:transition-transform after:duration-200 after:ease-in-out hover:after:scale-x-100">
                    Danh mục
                  </span>

                  <MenuDropDown
                    items={[
                      { name: "Tất cả", href: "/books/all" },
                      ...categories.map((c) => ({
                        name: c.name,
                        href: `/books/${c.slug}`,
                      })),
                    ]}
                  />
                </li>

                <li className="cursor-pointer relative after:content-[''] after:absolute after:-bottom-2.5 after:left-0 after:w-full after:h-[1.5px] after:bg-black after:origin-left after:scale-x-0 after:transition-transform after:duration-200 after:ease-in-out hover:after:scale-x-100">
                  <Link to={"/sale"}>Giảm giá</Link>
                </li>
              </ul>
            </nav>

            <div className="hidden lg:flex items-center gap-5">
              <SearchDesktop />

              <div ref={desktopProfileRef} className="relative">
                <button
                  type="button"
                  aria-label={user ? "Mở menu tài khoản" : "Đăng nhập"}
                  aria-expanded={profileMenuOpen}
                  onClick={toggleProfileMenu}
                  className="flex h-10 w-10 items-center justify-center rounded-full text-gray-700 transition hover:bg-gray-100 hover:text-[#C62028] focus-visible:outline focus-visible:outline-2 focus-visible:outline-[#C62028]"
                >
                  <CiUser size={24} />
                </button>
                <ProfileMenu
                  profileMenuOpen={profileMenuOpen}
                  user={user}
                  onClose={() => setProfileMenuOpen(false)}
                />
              </div>

              <Link to={"/cart"} className="relative" data-testid="cart">
                <CiShoppingCart size={26} />

                <small
                  className="absolute flex items-center justify-center
    top-[-9px] right-[-11px]
    bg-[#C62028] text-white text-[0.7rem] font-medium leading-none
    rounded-full w-[20px] h-[20px]"
                >
                  {totalQuantity}
                </small>
              </Link>
            </div>

            {/* Mobile Search */}
            <SearchMobile
              onToggleSearch={toggleSearch}
              searchOpen={searchOpen}
            />

            {/* Mobile */}
            <div className="flex lg:hidden items-center gap-4 relative">
              <button onClick={toggleSearch} className="text-gray-800">
                <CiSearch size={24} />
              </button>

              <div ref={mobileProfileRef} className="relative">
                <button
                  type="button"
                  aria-label={user ? "Mở menu tài khoản" : "Đăng nhập"}
                  aria-expanded={profileMenuOpen}
                  onClick={toggleProfileMenu}
                  className="flex h-10 w-10 items-center justify-center rounded-full text-gray-700 transition hover:bg-gray-100 hover:text-[#C62028] focus-visible:outline focus-visible:outline-2 focus-visible:outline-[#C62028]"
                >
                  <CiUser size={24} />
                </button>
                <ProfileMenu
                  profileMenuOpen={profileMenuOpen}
                  user={user}
                  onClose={() => setProfileMenuOpen(false)}
                />
              </div>

              <Link to={"/cart"} className="relative" data-testid="cart">
                <CiShoppingCart size={26} />

                <small
                  className="absolute flex items-center justify-center 
    top-[-9px] right-[-11px] 
    bg-[#C62028] text-white text-[0.7rem] font-medium leading-none 
    rounded-full w-[20px] h-[20px]"
                >
                  {totalQuantity}
                </small>
              </Link>

              <button onClick={toggleMobileMenu}>
                <AiOutlineMenu size={24} />
              </button>
            </div>
          </div>

          <MenuMobile isOpen={menuMobileOpen} onToggleMenu={toggleMobileMenu} />
        </div>
      </header>

      {searchOpen && <Overplay onClose={toggleSearch} IndexForZ={12} />}
    </>
  );
}

export default Header;
