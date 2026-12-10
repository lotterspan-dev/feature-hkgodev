import { useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useNavigate, useSearchParams } from 'react-router'

import { login } from '../../api/endpoints'
import { useAuth } from '../../auth'
import { safeNext } from '../../paths'
import { AuthArt } from '../../components/home'
import { ErrorBox, Field } from '../../components/ui'
import { useAction } from '../../useAsync'

/** /login (17.11): sau khi đăng nhập quay lại trang cũ (?next=). Không lưu hay log mật khẩu. */
export function Login() {
  const { t } = useTranslation()
  const [params] = useSearchParams()
  const navigate = useNavigate()
  const { signIn } = useAuth()
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const action = useAction()

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    const token = await action.run(() => login(email.trim(), password))
    if (token) {
      signIn(token.accessToken)
      navigate(safeNext(params.get('next')), { replace: true })
    }
  }

  return (
    <div className="auth-wrap">
      <AuthArt />
      <section className="card stack auth-card">
      <h1>{t('auth.loginTitle')}</h1>
      {params.get('expired') ? <div className="alert alert-warn" role="status">{t('auth.expired')}</div> : null}
      <ErrorBox error={action.error} />
      <form className="stack" onSubmit={onSubmit}>
        <Field id="email" label={t('auth.email')}>
          <input id="email" type="email" value={email} onChange={(e) => setEmail(e.target.value)} required autoComplete="email" />
        </Field>
        <Field id="password" label={t('auth.password')}>
          <input id="password" type="password" value={password} onChange={(e) => setPassword(e.target.value)} required
            autoComplete="current-password" />
        </Field>
        <button className="btn btn-primary" type="submit" disabled={action.busy}>
          {action.busy ? t('common.sending') : t('auth.login')}
        </button>
      </form>
      <p>{t('auth.noAccount')} <Link to={`/register?next=${encodeURIComponent(params.get('next') ?? '')}`}>{t('auth.register')}</Link></p>
    </section>
    </div>
  )
}
