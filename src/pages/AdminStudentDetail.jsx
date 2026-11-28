import { useState, useEffect } from 'react';
import { useParams, Link } from 'react-router-dom';
import {
  ArrowLeft,
  GraduationCap,
  Mail,
  Phone,
  MapPin,
  FileText,
  Eye,
  Download,
  Loader2,
  AlertCircle,
  Building2,
  CheckCircle2,
  Award,
  Layers,
  ExternalLink,
  KeyRound,
  X,
} from 'lucide-react';
import { getStudentById, sendStudentPasswordResetEmail } from '../services/api/adminService';
import EmptyState from '../components/EmptyState';
import { ProfileSkeleton } from '../components/Skeleton';
import LoadingSpinner from '../components/LoadingSpinner';
import { toastSuccess, toastError } from '../utils/toast';
import {
  getStudentResume,
  getResumeViewUrl,
  getResumeDownloadUrl,
  formatFileSize,
} from '../services/fileUploadService';

export default function AdminStudentDetail() {
  const { id } = useParams();
  const studentId = parseInt(id, 10);

  const [student, setStudent] = useState(null);
  const [loadingStudent, setLoadingStudent] = useState(true);
  const [resume, setResume] = useState(null);
  const [loadingResume, setLoadingResume] = useState(true);
  const [error, setError] = useState(null);
  const [showResetConfirm, setShowResetConfirm] = useState(false);
  const [sendingReset, setSendingReset] = useState(false);

  const handleSendResetEmail = async () => {
    if (!studentId || sendingReset) return;
    setSendingReset(true);
    try {
      await sendStudentPasswordResetEmail(studentId);
      toastSuccess(`Password reset email sent to ${student?.email || student?.name || 'student'}.`);
      setShowResetConfirm(false);
    } catch (err) {
      toastError(err, 'Failed to send password reset email.');
    } finally {
      setSendingReset(false);
    }
  };

  useEffect(() => {
    let isMounted = true;

    const loadData = async () => {
      setLoadingStudent(true);
      setError(null);

      try {
        const studentData = await getStudentById(studentId);
        if (isMounted) {
          if (studentData) {
            setStudent({
              id: studentData.id,
              name: studentData.fullName || 'Student',
              dept: studentData.department || (studentData.departmentCode ? `${studentData.departmentCode} Dept` : 'General'),
              cgpa: studentData.cgpa ? Number(studentData.cgpa) : null,
              sem: studentData.semester || 'N/A',
              profile: studentData.profileCompletionPercent ?? 75,
              status: studentData.placementStatus || 'PENDING',
              email: studentData.email,
              phone: studentData.phone || 'Not provided',
              address: studentData.address || 'Not provided',
              degree: studentData.degree || 'B.E Engineering',
              college: studentData.college || 'Government College of Engineering, Srirangam',
              year: studentData.batch || '2022-2026',
              rollNo: studentData.rollNo || 'N/A',
              about: studentData.about || 'Student has not filled their summary yet.',
              skills: ['Computer Science', 'Technical Problem Solving'],
              projects: Array.isArray(studentData.projects) ? studentData.projects : [],
            });
          } else {
            setError('Student profile not found in backend records.');
          }
        }
      } catch (err) {
        if (isMounted) {
          setError(err.message || 'Error loading student profile.');
        }
      } finally {
        if (isMounted) {
          setLoadingStudent(false);
        }
      }

      // Fetch resume
      setLoadingResume(true);
      try {
        const res = await getStudentResume(studentId);
        if (isMounted && res.success && res.data) {
          setResume({
            fileName: res.data.fileName || 'Student_Resume.pdf',
            fileSize: res.data.fileSize,
            uploadedAt: res.data.uploadedAt,
            status: res.data.status || 'VERIFIED',
            viewUrl: res.data.downloadUrl || res.data.resumeUrl || getResumeViewUrl(studentId),
            downloadUrl: res.data.downloadUrl || getResumeDownloadUrl(studentId),
          });
        } else {
          setResume(null);
        }
      } catch {
        if (isMounted) setResume(null);
      } finally {
        if (isMounted) setLoadingResume(false);
      }
    };

    if (studentId) {
      loadData();
    }

    return () => {
      isMounted = false;
    };
  }, [studentId]);

  if (loadingStudent) {
    return <ProfileSkeleton />;
  }

  if (error || !student) {
    return (
      <main className="flex-1 flex items-center justify-center p-8">
        <div className="w-full max-w-md">
          <EmptyState
            type="not-found"
            icon={GraduationCap}
            title={error || 'Student Profile Not Found'}
            description={`Unable to locate student records with ID "${studentId}" in the Placement Cell system.`}
            action={{
              label: 'Back to Students Directory',
              to: '/admin/students',
              icon: ArrowLeft,
            }}
          />
        </div>
      </main>
    );
  }

  return (
    <main className="flex-1 px-4 md:px-8 py-6 overflow-x-hidden">
      <Link
        to="/admin/students"
        className="inline-flex items-center gap-1.5 text-blue-600 text-sm hover:underline mb-5 font-medium"
      >
        <ArrowLeft className="w-4 h-4" /> Back to Students
      </Link>

      <div className="grid lg:grid-cols-3 gap-6">
        <div className="lg:col-span-2 space-y-5">
          {/* Profile Header */}
          <div className="bg-white rounded-2xl shadow-sm border border-gray-100 overflow-hidden">
            <div className="h-28 bg-gradient-to-r from-blue-600 to-indigo-600" />
            <div className="p-5 relative">
              <div className="absolute -top-12 left-5">
                <div className="w-20 h-20 rounded-full border-4 border-white bg-blue-600 flex items-center justify-center text-white text-2xl font-bold shadow-md">
                  {student.name[0]}
                </div>
              </div>
              <div className="mt-10">
                <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-2">
                  <div>
                    <h2 className="text-xl font-bold text-gray-900">{student.name}</h2>
                    <p className="text-gray-600 text-sm">{student.degree}</p>
                    <p className="text-gray-400 text-xs flex items-center gap-1 mt-0.5">
                      <GraduationCap className="w-3.5 h-3.5 text-blue-500" /> {student.college}
                    </p>
                  </div>
                  <div className="flex items-center gap-2">
                    <span
                      className={`text-xs px-2.5 py-1 rounded-full font-bold uppercase tracking-wider ${
                        student.status === 'PLACED' || student.status === 'Placed'
                          ? 'bg-green-100 text-green-700'
                          : 'bg-blue-100 text-blue-700'
                      }`}
                    >
                      {student.status}
                    </span>
                  </div>
                </div>

                <div className="flex flex-wrap gap-2 mt-4 pt-3 border-t border-gray-100">
                  <span className="text-xs bg-gray-100 text-gray-700 px-2.5 py-1 rounded-full font-medium">
                    Roll No: {student.rollNo}
                  </span>
                  <span className="text-xs bg-blue-50 text-blue-700 px-2.5 py-1 rounded-full font-medium">
                    {student.dept}
                  </span>
                  {student.cgpa && (
                    <span className="text-xs bg-green-50 text-green-700 px-2.5 py-1 rounded-full font-medium">
                      CGPA: {student.cgpa}
                    </span>
                  )}
                  {student.sem && (
                    <span className="text-xs bg-purple-50 text-purple-700 px-2.5 py-1 rounded-full font-medium">
                      Sem: {student.sem}
                    </span>
                  )}
                </div>
              </div>
            </div>
          </div>

          {/* Resume Section */}
          <div className="bg-white p-5 rounded-2xl shadow-sm border border-gray-100">
            <h3 className="font-semibold text-lg text-gray-900 mb-3">Student Resume</h3>
            {loadingResume ? (
              <div className="flex items-center gap-2 text-sm text-gray-500 py-3">
                <Loader2 className="w-4 h-4 animate-spin text-blue-600" />
                <span>Loading resume details from backend...</span>
              </div>
            ) : resume ? (
              <div className="border border-gray-200 rounded-xl p-4 bg-gray-50/70 flex flex-col sm:flex-row items-start sm:items-center justify-between gap-3">
                <div className="flex items-center gap-3">
                  <div className="bg-blue-100 p-2.5 rounded-xl text-blue-600">
                    <FileText className="w-6 h-6" />
                  </div>
                  <div>
                    <p className="font-semibold text-sm text-gray-900 break-all">
                      {resume.fileName}
                    </p>
                    <div className="flex flex-wrap items-center gap-2 text-xs text-gray-500 mt-0.5">
                      {resume.fileSize && <span>{formatFileSize(resume.fileSize)}</span>}
                      {resume.fileSize && resume.uploadedAt && <span>•</span>}
                      {resume.uploadedAt && (
                        <span>Uploaded {new Date(resume.uploadedAt).toLocaleDateString()}</span>
                      )}
                      {resume.status && (
                        <>
                          <span>•</span>
                          <span
                            className={`px-2 py-0.5 rounded-full font-medium text-[10px] ${
                              resume.status === 'VERIFIED'
                                ? 'bg-green-100 text-green-700'
                                : resume.status === 'REJECTED'
                                ? 'bg-red-100 text-red-700'
                                : 'bg-yellow-100 text-yellow-700'
                            }`}
                          >
                            {resume.status}
                          </span>
                        </>
                      )}
                    </div>
                  </div>
                </div>

                <div className="flex items-center gap-2 w-full sm:w-auto justify-end">
                  {resume.viewUrl && (
                    <a
                      href={resume.viewUrl}
                      target="_blank"
                      rel="noopener noreferrer"
                      className="inline-flex items-center gap-1.5 text-xs font-semibold text-gray-700 bg-white hover:bg-gray-100 border border-gray-200 px-3 py-1.5 rounded-lg transition"
                    >
                      <Eye className="w-3.5 h-3.5" /> View
                    </a>
                  )}
                  {resume.downloadUrl && (
                    <a
                      href={resume.downloadUrl}
                      target="_blank"
                      rel="noopener noreferrer"
                      className="inline-flex items-center gap-1.5 text-xs font-semibold text-blue-600 bg-blue-50 hover:bg-blue-100 border border-blue-200 px-3 py-1.5 rounded-lg transition"
                    >
                      <Download className="w-3.5 h-3.5" /> Download
                    </a>
                  )}
                </div>
              </div>
            ) : (
              <EmptyState
                type="empty"
                icon={FileText}
                title="No Resume Uploaded"
                description="The student has not yet uploaded a verified resume file."
                compact
                className="border-dashed border-gray-300 bg-gray-50/50"
              />
            )}
          </div>

          {/* Academic & Contact Details */}
          <div className="bg-white p-5 rounded-2xl shadow-sm border border-gray-100">
            <h3 className="font-semibold text-lg text-gray-900 mb-3">Profile Information</h3>
            <div className="grid sm:grid-cols-2 gap-4 text-sm">
              <div className="space-y-2">
                <p className="flex items-center gap-2 text-gray-600">
                  <Mail className="w-4 h-4 text-blue-500 shrink-0" /> {student.email}
                </p>
                <p className="flex items-center gap-2 text-gray-600">
                  <Phone className="w-4 h-4 text-blue-500 shrink-0" /> {student.phone}
                </p>
                <p className="flex items-center gap-2 text-gray-600">
                  <MapPin className="w-4 h-4 text-blue-500 shrink-0" /> {student.address}
                </p>
              </div>
              <div className="space-y-2">
                <p className="text-gray-600">
                  <span className="font-medium text-gray-700">Batch:</span> {student.year}
                </p>
                <p className="text-gray-600">
                  <span className="font-medium text-gray-700">Department:</span> {student.dept}
                </p>
                <p className="text-gray-600">
                  <span className="font-medium text-gray-700">CGPA:</span>{' '}
                  {student.cgpa !== null ? student.cgpa : 'N/A'}
                </p>
              </div>
            </div>

            <div className="mt-4 pt-4 border-t border-gray-100">
              <p className="text-xs font-semibold text-gray-500 uppercase mb-1">About</p>
              <p className="text-sm text-gray-700 leading-relaxed">{student.about}</p>
            </div>
          </div>

          {/* Student Projects Showcase */}
          <div className="bg-white p-5 rounded-2xl shadow-sm border border-gray-100">
            <div className="flex items-center justify-between mb-3">
              <h3 className="font-semibold text-lg text-gray-900">Projects Showcase</h3>
              <span className="text-xs font-semibold px-2.5 py-0.5 rounded-full bg-purple-50 text-purple-700">
                {student.projects?.length || 0} Projects
              </span>
            </div>

            {student.projects && student.projects.length > 0 ? (
              <div className="space-y-3">
                {student.projects.map((proj) => (
                  <div
                    key={proj.id || proj.title}
                    className="border border-gray-100 rounded-xl p-4 bg-gray-50/50 hover:bg-gray-50 transition"
                  >
                    <div className="flex items-start justify-between gap-3">
                      <div>
                        <h4 className="font-bold text-sm text-gray-900">{proj.title}</h4>
                        <p className="text-xs text-gray-500 mt-1 leading-relaxed">{proj.description}</p>
                      </div>
                      {proj.liveUrl && (
                        <a
                          href={proj.liveUrl}
                          target="_blank"
                          rel="noopener noreferrer"
                          className="text-blue-600 hover:text-blue-700 p-1 shrink-0"
                          title="View Live Project"
                        >
                          <ExternalLink className="w-4 h-4" />
                        </a>
                      )}
                    </div>
                    {proj.technologies && proj.technologies.length > 0 && (
                      <div className="flex flex-wrap gap-1.5 mt-2.5">
                        {proj.technologies.map((tech) => (
                          <span
                            key={tech}
                            className="text-[11px] bg-white border border-gray-200 text-gray-700 px-2 py-0.5 rounded-md font-medium"
                          >
                            {tech}
                          </span>
                        ))}
                      </div>
                    )}
                  </div>
                ))}
              </div>
            ) : (
              <EmptyState
                type="empty"
                icon={Layers}
                title="No Projects Showcased"
                description="This student has not yet added any portfolio projects to their profile."
                compact
                className="border-dashed border-gray-200 bg-gray-50/50"
              />
            )}
          </div>
        </div>

        {/* Sidebar */}
        <div className="space-y-5">
          {/* Profile Completion */}
          <div className="bg-white p-5 rounded-2xl shadow-sm border border-gray-100">
            <div className="flex justify-between text-sm font-semibold mb-2">
              <span className="text-gray-900">Profile Completion</span>
              <span className="text-blue-600">{student.profile}%</span>
            </div>
            <div className="w-full bg-gray-100 h-2 rounded-full overflow-hidden">
              <div
                className="bg-blue-600 h-full rounded-full"
                style={{ width: `${student.profile}%` }}
              />
            </div>
          </div>

          {/* Placement Status */}
          <div className="bg-white p-5 rounded-2xl shadow-sm border border-gray-100">
            <h3 className="font-semibold text-sm text-gray-900 mb-3">Placement Verification</h3>
            <div
              className={`p-3 rounded-xl border ${
                student.status === 'PLACED' || student.status === 'Placed'
                  ? 'bg-green-50 border-green-200 text-green-800'
                  : 'bg-blue-50 border-blue-200 text-blue-800'
              }`}
            >
              <div className="flex items-center gap-2 font-bold text-sm">
                <Award className="w-4 h-4" />
                <span>{student.status}</span>
              </div>
            </div>
          </div>

          {/* Account & Security */}
          <div className="bg-white p-5 rounded-2xl shadow-sm border border-gray-100">
            <h3 className="font-semibold text-sm text-gray-900 mb-3">Account & Security</h3>
            <p className="text-xs text-gray-500 mb-3 leading-relaxed">
              Send a single-use password recovery link to the student&apos;s registered email.
            </p>
            <button
              type="button"
              onClick={() => setShowResetConfirm(true)}
              className="w-full inline-flex items-center justify-center gap-2 px-3 py-2 border border-blue-600 text-blue-600 hover:bg-blue-50 rounded-xl text-xs font-semibold transition"
            >
              <KeyRound className="w-3.5 h-3.5" />
              Email Password Reset Link
            </button>
          </div>
        </div>
      </div>

      {/* Reset Confirmation Modal */}
      {showResetConfirm && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/40 backdrop-blur-sm p-4">
          <div className="bg-white rounded-2xl max-w-sm w-full p-5 shadow-xl border border-gray-100 animate-in fade-in zoom-in-95 duration-150">
            <div className="flex items-center justify-between mb-3">
              <div className="flex items-center gap-2">
                <div className="p-2 bg-blue-100 rounded-xl text-blue-600">
                  <KeyRound className="w-5 h-5" />
                </div>
                <h3 className="font-bold text-gray-900 text-base">Send Password Reset Link?</h3>
              </div>
              <button
                type="button"
                onClick={() => setShowResetConfirm(false)}
                disabled={sendingReset}
                className="text-gray-400 hover:text-gray-600 p-1"
              >
                <X className="w-4 h-4" />
              </button>
            </div>
            <p className="text-sm text-gray-600 mb-4 leading-relaxed">
              A secure password reset email will be sent to{' '}
              <strong className="text-gray-900">{student?.email || student?.name}</strong>. The link expires in 15 minutes and can only be used once.
            </p>
            <div className="flex items-center justify-end gap-2">
              <button
                type="button"
                onClick={() => setShowResetConfirm(false)}
                disabled={sendingReset}
                className="px-3 py-2 text-xs font-medium text-gray-700 hover:bg-gray-100 rounded-lg transition"
              >
                Cancel
              </button>
              <button
                type="button"
                onClick={handleSendResetEmail}
                disabled={sendingReset}
                className="inline-flex items-center gap-1.5 px-4 py-2 text-xs font-semibold text-white bg-blue-600 hover:bg-blue-700 rounded-lg transition disabled:opacity-60"
              >
                {sendingReset ? (
                  <LoadingSpinner size="sm" color="white" label="Sending…" showLabel />
                ) : (
                  'Send Reset Email'
                )}
              </button>
            </div>
          </div>
        </div>
      )}
    </main>
  );
}
