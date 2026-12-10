import { useState } from 'react'
import axios from 'axios'
import { Link, useNavigate, useLocation } from 'react-router-dom'
import { GoogleLogin } from '@react-oauth/google'
import { Loader2, Eye, EyeOff, Mail, Lock } from 'lucide-react'
import { useAuth } from '@/contexts/AuthContext'
import logoSvg from '@/assets/logo-white.svg' // 남색 배경 위라 흰 방패(₩는 뚫려 배경색이 비침)

interface LocationState {
  from?: string
}

// 서버가 보낸 메시지(예: "이메일 또는 비밀번호가 틀렸습니다")를 우선, 없으면 기본 문구
function toErrorMessage(err: unknown, fallback: string) {
  const serverMessage = axios.isAxiosError<{ message?: string }>(err) ? err.response?.data?.message : undefined
  return serverMessage ?? (err instanceof Error ? err.message : fallback)
}

// 웹 클라이언트 ID가 설정된 경우에만 구글 로그인 버튼을 보여준다
const GOOGLE_LOGIN_ENABLED = Boolean(import.meta.env.VITE_GOOGLE_CLIENT_ID)

export default function LoginPage() {
  const navigate = useNavigate()
  const location = useLocation()
  const { login, loginWithGoogle } = useAuth()

  const from = (location.state as LocationState)?.from ?? '/'

  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [showPw, setShowPw] = useState(false)
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState('')

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault()
    if (!email.trim() || !password.trim()) return
    setLoading(true)
    setError('')
    try {
      await login(email.trim(), password)
      navigate(from, { replace: true })
    } catch (err) {
      setError(toErrorMessage(err, '로그인에 실패했습니다.'))
    } finally {
      setLoading(false)
    }
  }

  // 구글 로그인: 구글이 준 ID 토큰(credential)을 서버에 보내 로그인 (같은 이메일 계정이 있으면 그 계정으로)
  const handleGoogleCredential = async (credential?: string) => {
    if (!credential) {
      setError('구글 로그인 정보를 받지 못했습니다.')
      return
    }
    setLoading(true)
    setError('')
    try {
      await loginWithGoogle(credential)
      navigate(from, { replace: true })
    } catch (err) {
      setError(toErrorMessage(err, '구글 로그인에 실패했습니다.'))
    } finally {
      setLoading(false)
    }
  }

  return (
    <div className="min-h-screen flex flex-col" style={{ background: 'linear-gradient(160deg, #0F2952 0%, #1A5BAB 60%, var(--auth-bottom) 100%)' }}>

      {/* 배경 장식 */}
      <div className="absolute top-[-60px] right-[-60px] w-52 h-52 rounded-full bg-white/5 pointer-events-none" />
      <div className="absolute top-[30px] right-[-20px] w-32 h-32 rounded-full bg-white/5 pointer-events-none" />
      <div className="absolute top-[80px] left-[-40px] w-40 h-40 rounded-full bg-white/5 pointer-events-none" />

      {/* 상단 로고 */}
      <div className="flex flex-col items-center justify-center pt-14 pb-10 px-6">
        <div className="w-20 h-20 rounded-3xl bg-white/15 flex items-center justify-center mb-5 shadow-lg">
          <img src={logoSvg} alt="돈킴이 로고" className="w-13 h-13" />
        </div>
        <h1 className="text-3xl font-bold text-white tracking-tight">돈킴이</h1>
        <p className="text-sm text-white/50 mt-1.5">AI 피싱 탐지 플랫폼</p>
      </div>

      {/* 폼 카드 */}
      <div className="flex-1 bg-card rounded-t-[2rem] px-6 pt-8 pb-10 shadow-2xl">
        <h2 className="text-2xl font-bold text-[#0F2952] dark:text-ink mb-1">로그인</h2>
        <p className="text-sm text-faint mb-7">안전한 금융 보호를 시작하세요</p>

        <form onSubmit={handleSubmit} className="space-y-4">
          {/* 이메일 */}
          <div>
            <label className="text-xs font-semibold text-muted mb-2 block">이메일</label>
            <div className="relative">
              <Mail className="absolute left-4 top-1/2 -translate-y-1/2 w-4 h-4 text-faint pointer-events-none" />
              <input
                type="email"
                value={email}
                onChange={(e) => setEmail(e.target.value)}
                placeholder="example@email.com"
                autoComplete="email"
                className="w-full pl-11 pr-4 py-3.5 rounded-2xl bg-subtle border border-line-strong text-sm focus:outline-none focus:ring-2 focus:ring-[#1A5BAB]/30 focus:border-[#1A5BAB]/40 focus:bg-card transition-all placeholder-faintest"
              />
            </div>
          </div>

          {/* 비밀번호 */}
          <div>
            <label className="text-xs font-semibold text-muted mb-2 block">비밀번호</label>
            <div className="relative">
              <Lock className="absolute left-4 top-1/2 -translate-y-1/2 w-4 h-4 text-faint pointer-events-none" />
              <input
                type={showPw ? 'text' : 'password'}
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                placeholder="비밀번호를 입력하세요"
                autoComplete="current-password"
                className="w-full pl-11 pr-12 py-3.5 rounded-2xl bg-subtle border border-line-strong text-sm focus:outline-none focus:ring-2 focus:ring-[#1A5BAB]/30 focus:border-[#1A5BAB]/40 focus:bg-card transition-all placeholder-faintest"
              />
              <button
                type="button"
                onClick={() => setShowPw((v) => !v)}
                className="absolute right-4 top-1/2 -translate-y-1/2 text-faint hover:text-ink-3 transition-colors"
              >
                {showPw ? <EyeOff className="w-4 h-4" /> : <Eye className="w-4 h-4" />}
              </button>
            </div>
          </div>

          {error && (
            <div className="flex items-center gap-2.5 text-sm text-red-600 dark:text-red-400 bg-red-50 dark:bg-red-500/15 rounded-2xl px-4 py-3 border border-red-100 dark:border-red-500/25">
              <span className="w-1.5 h-1.5 rounded-full bg-red-500 shrink-0" />
              {error}
            </div>
          )}

          <button
            type="submit"
            disabled={!email.trim() || !password.trim() || loading}
            className="w-full py-4 rounded-2xl text-sm font-bold disabled:opacity-50 active:scale-[0.98] transition-all flex items-center justify-center gap-2 mt-2 shadow-md shadow-blue-200 dark:shadow-none"
            style={{ background: 'linear-gradient(135deg, #0F2952 0%, #1A5BAB 100%)', color: 'white' }}
          >
            {loading ? <><Loader2 className="w-4 h-4 animate-spin" />로그인 중...</> : '로그인'}
          </button>
        </form>

        {/* 구분선 */}
        <div className="flex items-center gap-3 my-6">
          <div className="flex-1 h-px bg-fill" />
          <span className="text-xs text-faint">또는</span>
          <div className="flex-1 h-px bg-fill" />
        </div>

        {GOOGLE_LOGIN_ENABLED && (
          <div className="flex justify-center mb-6">
            <GoogleLogin
              onSuccess={(res) => handleGoogleCredential(res.credential)}
              onError={() => setError('구글 로그인 창을 열지 못했습니다. 잠시 후 다시 시도해 주세요.')}
              text="signin_with"
              shape="pill"
            />
          </div>
        )}

        <div className="text-center">
          <p className="text-sm text-faint">
            계정이 없으신가요?{' '}
            <Link to="/register" className="text-[#1A5BAB] dark:text-blue-400 font-bold hover:underline">
              회원가입
            </Link>
          </p>
        </div>
      </div>
    </div>
  )
}
