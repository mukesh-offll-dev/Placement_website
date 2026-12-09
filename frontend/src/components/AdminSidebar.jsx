import { Link, NavLink, useNavigate } from 'react-router-dom';
import {
  LayoutDashboard,
  Users,
  Briefcase,
  Bell,
  LogOut,
  FileCheck,
  X,
  Building2,
  ShieldCheck,
  History,
  Settings,
  UserCog,
  Trophy,
} from 'lucide-react';
import { useAuth } from '../context/AuthContext';
import BrandLogo from './BrandLogo';
import { toastInfo } from '../utils/toast';

// adminOnly entries are hidden from placement officers (the backend refuses them anyway).
const navItems = [
  { to: '/admin/dashboard', icon: LayoutDashboard, label: 'Dashboard' },
  { to: '/admin/applications', icon: FileCheck, label: 'Applications' },
  { to: '/admin/placements', icon: Trophy, label: 'Placement Records' },
  { to: '/admin/students', icon: Users, label: 'Students' },
  { to: '/admin/jobs', icon: Briefcase, label: 'Job Drives' },
  { to: '/admin/departments', icon: Building2, label: 'Departments & Faculty', adminOnly: true },
  { to: '/admin/officers', icon: UserCog, label: 'Placement Officers', adminOnly: true },
  { to: '/admin/verifications', icon: ShieldCheck, label: 'Verifications', adminOnly: true, badge: 'pending' },
  { to: '/admin/audit-logs', icon: History, label: 'Audit Log', adminOnly: true },
  { to: '/admin/notifications', icon: Bell, label: 'Notifications', badge: 'unread' },
];

export default function AdminSidebar({ mobileOpen = false, onCloseMobile = () => {}, unreadCount = 0, pendingCount = 0 }) {
  const navigate = useNavigate();
  const { user: currentUser, logout, role } = useAuth();
  const items = navItems.filter((item) => !item.adminOnly || role === 'ADMIN');
  const badges = { unread: unreadCount, pending: pendingCount };

  const handleLogout = () => {
    logout();
    toastInfo('You have been signed out successfully.');
    navigate('/admin/login', { replace: true });
  };

  const sidebarContent = (
    <div className="flex flex-col h-full bg-white border-r border-gray-200">
      {/* Brand Header */}
      <div className="px-5 py-5 border-b border-gray-100 flex items-center justify-between">
        <Link to="/admin/dashboard" onClick={onCloseMobile} className="flex items-center gap-3" aria-label="Admin dashboard">
          <BrandLogo className="h-11 shrink-0" />
          <div>
            <p className="font-bold text-sm text-gray-900 leading-tight">GCE Srirangam</p>
            <div className="inline-flex items-center px-1.5 py-0.5 rounded-full text-[10px] font-semibold bg-blue-50 text-blue-700 mt-0.5">
              Admin Portal
            </div>
          </div>
        </Link>
        {/* Mobile close button */}
        <button
          onClick={onCloseMobile}
          className="p-1.5 rounded-lg text-gray-400 hover:text-gray-600 hover:bg-gray-100 md:hidden"
          aria-label="Close sidebar"
        >
          <X className="w-5 h-5" />
        </button>
      </div>

      {/* Navigation section */}
      <div className="px-3 py-4 flex-1 overflow-y-auto space-y-1">
        <p className="px-3 text-[11px] font-semibold text-gray-400 uppercase tracking-wider mb-2">
          Management
        </p>
        {items.map(({ to, icon: NavIcon, label, badge }) => (
          <NavLink
            key={to}
            to={to}
            onClick={onCloseMobile}
            className={({ isActive }) =>
              `flex items-center justify-between px-3.5 py-2.5 rounded-xl text-sm font-medium transition-all duration-150 ${
                isActive
                  ? 'bg-blue-600 text-white shadow-sm shadow-blue-200 font-semibold'
                  : 'text-gray-600 hover:bg-gray-100 hover:text-gray-900'
              }`
            }
          >
            {({ isActive }) => (
              <>
                <div className="flex items-center gap-3">
                  <NavIcon className={`w-4 h-4 ${isActive ? 'text-white' : 'text-gray-500'}`} />
                  <span>{label}</span>
                </div>
                {badge && badges[badge] > 0 && (
                  <span
                    className={`text-[11px] font-bold px-2 py-0.5 rounded-full ${
                      isActive ? 'bg-white/20 text-white' : badge === 'pending' ? 'bg-amber-100 text-amber-700' : 'bg-blue-100 text-blue-700'
                    }`}
                  >
                    {badges[badge] > 99 ? '99+' : badges[badge]}
                  </span>
                )}
              </>
            )}
          </NavLink>
        ))}
      </div>

      {/* User profile & Logout Footer */}
      <div className="p-3 border-t border-gray-100 bg-gray-50/70">
        <div className="flex items-center justify-between p-2 rounded-xl bg-white border border-gray-200 shadow-xs mb-2">
          <div className="flex items-center gap-2.5 min-w-0">
            <div className="relative w-8 h-8 rounded-lg bg-gradient-to-tr from-blue-600 to-indigo-600 text-white flex items-center justify-center font-bold text-xs shrink-0 shadow-xs">
              A
              <span className="absolute -bottom-0.5 -right-0.5 w-2.5 h-2.5 bg-emerald-500 border-2 border-white rounded-full"></span>
            </div>
            <div className="min-w-0">
              <p className="text-xs font-bold text-gray-900 truncate">
                {currentUser?.fullName || 'Placement Officer'}
              </p>
              <p className="text-[10px] text-gray-500 truncate">
                {currentUser?.email || ''}
              </p>
            </div>
          </div>
          <NavLink
            to="/admin/account"
            onClick={onCloseMobile}
            title="Account settings"
            aria-label="Account settings"
            className="p-1.5 text-gray-400 hover:text-blue-600 hover:bg-blue-50 rounded-lg transition-colors shrink-0"
          >
            <Settings className="w-4 h-4" />
          </NavLink>
          <button
            onClick={handleLogout}
            title="Logout"
            className="p-1.5 text-gray-400 hover:text-red-600 hover:bg-red-50 rounded-lg transition-colors shrink-0"
          >
            <LogOut className="w-4 h-4" />
          </button>
        </div>
      </div>
    </div>
  );

  return (
    <>
      {/* Desktop fixed sidebar */}
      <aside className="hidden md:block w-64 h-screen sticky top-0 shrink-0 z-30">
        {sidebarContent}
      </aside>

      {/* Mobile Drawer Backdrop and Drawer */}
      {mobileOpen && (
        <div className="fixed inset-0 z-50 md:hidden flex">
          <div
            className="fixed inset-0 bg-gray-900/50 backdrop-blur-xs transition-opacity"
            onClick={onCloseMobile}
          />
          <div className="relative w-72 max-w-[85vw] h-full shadow-2xl z-10 animate-in slide-in-from-left duration-200">
            {sidebarContent}
          </div>
        </div>
      )}
    </>
  );
}
